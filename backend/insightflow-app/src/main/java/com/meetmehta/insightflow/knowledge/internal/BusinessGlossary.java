package com.meetmehta.insightflow.knowledge.internal;

import static com.meetmehta.insightflow.analytics.api.MetricDefinition.CURRENT;
import static com.meetmehta.insightflow.knowledge.internal.GeminiEmbeddings.*;

import com.meetmehta.insightflow.analytics.api.MetricDefinition;
import com.meetmehta.insightflow.analytics.api.QueryPlan.Metric;
import com.meetmehta.insightflow.knowledge.api.Glossary;
import java.util.*;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@Service
class BusinessGlossary implements Glossary, ApplicationRunner {
  private final JdbcTemplate jdbc;
  private final TransactionTemplate tx;
  private final JsonMapper json;
  private final GeminiEmbeddings embeddings;

  BusinessGlossary(
      JdbcTemplate jdbc,
      TransactionTemplate tx,
      JsonMapper json,
      ObjectProvider<GeminiEmbeddings> provider) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.json = json;
    embeddings = provider.getIfAvailable();
  }

  @Override
  public void run(ApplicationArguments args) {
    tx.executeWithoutResult(
        status -> {
          for (var d : CURRENT) {
            if (stored(d).isEmpty())
              jdbc.update(
                  "insert into glossary_revision(metric,revision,content) values (?,?,?)",
                  d.metric().name(),
                  d.revision(),
                  json.writeValueAsString(d));
          }
          if (!compatible())
            throw new IllegalStateException("Changed glossary content requires a new revision");
        });
    if (args.containsOption("index-glossary")) {
      index();
      LoggerFactory.getLogger(BusinessGlossary.class)
          .info("Indexed {} glossary definitions with {}", CURRENT.size(), MODEL);
    }
  }

  private List<String> stored(MetricDefinition d) {
    return jdbc.queryForList(
        "select content from glossary_revision where metric=? and revision=?",
        String.class,
        d.metric().name(),
        d.revision());
  }

  private boolean compatible() {
    return CURRENT.stream().allMatch(d -> stored(d).equals(List.of(json.writeValueAsString(d))));
  }

  void index() {
    if (embeddings == null || !compatible())
      throw new IllegalStateException("Indexing requires AI and approved definitions");
    // Finish remote work before opening a transaction. Publish the entire set together.
    var vectors = new LinkedHashMap<MetricDefinition, String>();
    for (var d : CURRENT)
      vectors.put(
          d, vector(embeddings.document(d.title() + " (" + d.aliases() + "). " + d.text())));
    tx.executeWithoutResult(
        status ->
            vectors.forEach(
                (d, v) ->
                    jdbc.update(
                        """
      insert into glossary_embedding(metric,revision,model,dimensions,embedding)
      values (?,?,?,?,cast(? as vector))
      on conflict (metric,revision,model,dimensions) do update set embedding=excluded.embedding
      """,
                        d.metric().name(),
                        d.revision(),
                        MODEL,
                        DIMENSIONS,
                        v)));
  }

  private static String vector(float[] values) {
    if (values.length != DIMENSIONS) throw new IllegalArgumentException("Invalid embedding size");
    boolean nonzero = false;
    for (float value : values) {
      if (!Float.isFinite(value)) throw new IllegalArgumentException("Invalid embedding");
      nonzero |= value != 0;
    }
    if (!nonzero) throw new IllegalArgumentException("Empty embedding");
    return Arrays.toString(values);
  }

  @Override
  @PreAuthorize("hasRole('ANALYST')")
  public List<MetricDefinition> retrieve(String question) {
    if (!compatible()) return List.of();
    if (embeddings == null) return fallback("disabled");
    try {
      var keys = new ArrayList<Object>();
      keys.add(MODEL);
      keys.add(DIMENSIONS);
      for (var d : CURRENT) {
        keys.add(d.metric().name());
        keys.add(d.revision());
      }
      String eligible =
          " from glossary_embedding where model=? and dimensions=? and (metric,revision) in ("
              + String.join(",", Collections.nCopies(CURRENT.size(), "(?,?)"))
              + ")";
      if (jdbc.queryForObject("select count(*)" + eligible, Integer.class, keys.toArray())
          != CURRENT.size()) return fallback("unindexed");
      keys.addFirst(vector(embeddings.question(question)));
      // Keep only positively correlated candidates. The planner can still reject both.
      var matches =
          jdbc.queryForList(
              "select metric from (select metric, embedding <=> cast(? as vector) as distance"
                  + eligible
                  + ") ranked where distance < 1 order by distance, metric limit 2",
              String.class,
              keys.toArray());
      return matches.stream()
          .map(name -> MetricDefinition.forMetric(Metric.valueOf(name)))
          .toList();
    } catch (RuntimeException unavailable) {
      return fallback("unavailable");
    }
  }

  private List<MetricDefinition> fallback(String reason) {
    LoggerFactory.getLogger(BusinessGlossary.class)
        .info("Using approved glossary fallback reason={}", reason);
    return CURRENT;
  }
}
