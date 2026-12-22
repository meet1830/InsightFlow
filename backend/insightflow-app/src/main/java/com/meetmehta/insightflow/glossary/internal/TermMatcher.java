package com.meetmehta.insightflow.glossary.internal;

import com.meetmehta.insightflow.glossary.api.GlossaryLookup;
import com.meetmehta.insightflow.identity.api.Access;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
class TermMatcher implements GlossaryLookup {
  private static final Pattern SPACE = Pattern.compile("(?U)\\s+");
  private final Access access;
  private final JdbcTemplate db;

  TermMatcher(Access access, JdbcTemplate db) {
    this.access = access;
    this.db = db;
  }

  @Override
  public List<Definition> matching(String question) {
    access.requireAnalyst();
    String normalized = normalize(question);
    // One statement snapshots all versions, independent of the glossary screen's pagination.
    return db
        .query(
            "SELECT id, version, term, definition FROM glossary_term ORDER BY term",
            (rs, row) ->
                new Definition(
                    rs.getObject("id", java.util.UUID.class),
                    rs.getLong("version"),
                    rs.getString("term"),
                    rs.getString("definition")))
        .stream()
        .filter(entry -> matches(normalized, entry.term()))
        .toList();
  }

  private static String normalize(String text) {
    return SPACE.matcher(text).replaceAll(" ").strip();
  }

  private static boolean matches(String question, String term) {
    String name = normalize(term);
    return !name.isEmpty()
        && Pattern.compile("(?iU)(?<!\\w)" + Pattern.quote(name) + "(?!\\w)")
            .matcher(question)
            .find();
  }
}
