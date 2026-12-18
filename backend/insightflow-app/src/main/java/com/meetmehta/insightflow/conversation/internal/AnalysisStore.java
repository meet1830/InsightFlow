package com.meetmehta.insightflow.conversation.internal;

import static com.meetmehta.insightflow.conversation.internal.Analysis.*;
import static com.meetmehta.insightflow.conversation.internal.Analysis.Stage.*;

import com.meetmehta.insightflow.analytics.api.QueryExecutor.Row;
import com.meetmehta.insightflow.identity.api.UserKey;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
class AnalysisStore implements ApplicationRunner {
  private final EntityManager entities;
  private final Conversations conversations;
  private final JdbcTemplate jdbc;
  private final JsonMapper json;

  AnalysisStore(
      EntityManager entities, Conversations conversations, JdbcTemplate jdbc, JsonMapper json) {
    this.entities = entities;
    this.conversations = conversations;
    this.jdbc = jdbc;
    this.json = json;
  }

  @Transactional
  public Snapshot create(UserKey owner, String question) {
    var conversation = conversations.save(new Conversation(owner, question));
    var analysis = new Analysis(conversation.id);
    entities.persist(analysis);
    return analysis.snapshot(json);
  }

  @Transactional(readOnly = true)
  public Snapshot read(long id) {
    var analysis = entities.find(Analysis.class, id);
    if (analysis == null) throw ConversationService.missing();
    return analysis.snapshot(json);
  }

  // The source cursor may already be in a read-only transaction on another pool.
  // Serialize cancellation and batch publication using the application row lock.
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public Snapshot advance(long id, Stage stage, Details details, List<Row> batch) {
    var analysis = entities.find(Analysis.class, id, LockModeType.PESSIMISTIC_WRITE);
    if (!analysis.stage.active()) return analysis.snapshot(json);
    if (!batch.isEmpty()) {
      var offset = new AtomicInteger(analysis.received);
      jdbc.batchUpdate(
          "insert into analysis_result_batches(analysis_id,row_number_in_result,payload) values (?,?,?)",
          batch,
          100,
          (ps, row) -> {
            ps.setLong(1, id);
            ps.setInt(2, offset.getAndIncrement());
            ps.setString(3, json.writeValueAsString(row));
          });
      analysis.received += batch.size();
      details =
          new Details(
              null,
              List.of(),
              null,
              null,
              json.valueToTree(batch.subList(0, Math.min(3, batch.size()))));
    }
    if ((stage == COMPLETED || stage == EMPTY)
        && analysis.received != details.answer().rowCount()) {
      stage = FAILED;
      details = Details.message("Incomplete result. Please try again.");
    }
    if (!stage.active() && stage != COMPLETED) {
      jdbc.update("delete from analysis_result_batches where analysis_id=?", id);
      analysis.received = 0;
    }
    analysis.stage = stage;
    analysis.details = json.writeValueAsString(details);
    analysis.updatedAt = Instant.now();
    analysis.revision++;
    return analysis.snapshot(json);
  }

  List<JsonNode> rows(long id, int offset) {
    return jdbc.query(
        "select payload from analysis_result_batches where analysis_id=? order by row_number_in_result limit 100 offset ?",
        (rs, i) -> json.readTree(rs.getString(1)),
        id,
        offset);
  }

  @Override
  @Transactional
  public void run(org.springframework.boot.ApplicationArguments args) {
    if (args.containsOption("index-glossary")) return;
    // Single application instance in V0.1. Workers cannot survive a restart.
    jdbc.update(
        "update analyses set stage='FAILED', details=?, received=0, revision=revision+1, updated_at=current_timestamp where stage in ('QUEUED','PLANNING','VALIDATING','EXECUTING')",
        json.writeValueAsString(Details.message("Interrupted by restart.")));
    jdbc.update(
        "delete from analysis_result_batches where analysis_id in (select id from analyses where stage='FAILED')");
  }
}
