package com.meetmehta.insightflow.workspace.internal;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.meetmehta.insightflow.execution.api.QueryExecutor;
import com.meetmehta.insightflow.generation.api.SqlGenerator;
import com.meetmehta.insightflow.glossary.api.GlossaryLookup.Definition;
import com.meetmehta.insightflow.identity.api.Access;
import com.meetmehta.insightflow.validation.api.SqlValidator;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

@Service
class QuestionService {
  private final Access access;
  private final SqlGenerator generator;
  private final SqlValidator validator;
  private final QueryExecutor executor;
  private final JdbcTemplate db;
  private final ObjectMapper json;

  QuestionService(
      Access access,
      SqlGenerator generator,
      SqlValidator validator,
      QueryExecutor executor,
      JdbcTemplate db,
      ObjectMapper json) {
    this.access = access;
    this.generator = generator;
    this.validator = validator;
    this.executor = executor;
    this.db = db;
    this.json = json;
  }

  sealed interface Result permits Answer, Clarification {}

  record Clarification(String clarification) implements Result {}

  record Binding(String type, String value) {}

  enum Kind {
    TABLE,
    DEFINITION
  }

  @JsonInclude(JsonInclude.Include.NON_NULL)
  record Answer(
      UUID id,
      String question,
      Kind type,
      List<Definition> definitions,
      String sql,
      List<Binding> parameters,
      List<String> assumptions,
      List<QueryExecutor.Column> columns,
      List<List<String>> rows,
      Boolean truncated)
      implements Result {
    Answer {
      // F010 snapshots predate glossary retrieval.
      if (type == null) type = Kind.TABLE;
      if (definitions == null) definitions = List.of();
    }

    @Override
    public String toString() {
      return "Answer[redacted]";
    }
  }

  static final class Failure extends RuntimeException {
    final HttpStatus status;

    Failure(HttpStatus status, String message) {
      super(message);
      this.status = status;
    }
  }

  Result ask(String question) {
    UUID owner = access.requireAnalyst();
    if (question.isBlank()) throw new Failure(HttpStatus.BAD_REQUEST, "Enter a question.");
    var generated = generator.generate(question.strip());
    if (generated instanceof SqlGenerator.Clarification followUp) {
      checkOwner(owner);
      return new Clarification(followUp.question());
    }
    if (generated instanceof SqlGenerator.DefinitionAnswer meaning)
      return save(
          owner,
          new Answer(
              UUID.randomUUID(),
              question.strip(),
              Kind.DEFINITION,
              meaning.definitions(),
              null,
              null,
              null,
              null,
              null,
              null));
    if (generated == SqlGenerator.InputFailure.GLOSSARY_UNAVAILABLE)
      throw new Failure(
          HttpStatus.SERVICE_UNAVAILABLE, "The shared glossary is unavailable. Try again.");
    if (generated instanceof SqlGenerator.ModelFailure)
      throw new Failure(HttpStatus.BAD_GATEWAY, "The model could not generate a query. Try again.");
    if (!(generated instanceof SqlGenerator.Candidate candidate))
      throw new Failure(HttpStatus.SERVICE_UNAVAILABLE, "The analytics schema is unavailable.");
    var validation = validator.validate(candidate);
    if (validation == SqlValidator.Rejection.SCHEMA_UNAVAILABLE)
      throw new Failure(HttpStatus.SERVICE_UNAVAILABLE, "The analytics schema is unavailable.");
    if (!(validation instanceof SqlValidator.ValidatedQuery query))
      throw new Failure(
          HttpStatus.UNPROCESSABLE_CONTENT,
          "The generated query failed validation. No query was run.");
    var result = executor.execute(query);
    if (result == QueryExecutor.Failure.TIMEOUT)
      throw new Failure(
          HttpStatus.GATEWAY_TIMEOUT, "The query exceeded 30 seconds. Narrow the question.");
    if (!(result instanceof QueryExecutor.Table table))
      throw new Failure(
          HttpStatus.SERVICE_UNAVAILABLE,
          "The query could not be completed. No rows were returned.");

    var bindings =
        query.parameters().stream()
            .map(p -> new Binding(p.type().name(), p.value().toString()))
            .toList();
    // Use column types plus exact text to avoid JavaScript numeric rounding.
    var rows =
        table.rows().stream()
            .map(row -> row.stream().map(cell -> Objects.toString(cell, null)).toList())
            .toList();
    var answer =
        new Answer(
            UUID.randomUUID(),
            question.strip(),
            Kind.TABLE,
            candidate.definitions(),
            query.sql(),
            bindings,
            candidate.assumptions(),
            table.columns(),
            rows,
            table.truncated());
    return save(owner, answer);
  }

  private Answer save(UUID owner, Answer answer) {
    String snapshot = json.writeValueAsString(answer);
    checkOwner(owner);
    // One atomic statement. Serialize with retirement without holding locks during model or SQL
    // work.
    int saved =
        db.update(
            """
 INSERT INTO answer_history (owner_id, answer_id, question, answer_type, snapshot)
 SELECT id, ?, ?, ?, CAST(? AS json) FROM membership WHERE id = ? AND active AND analyst FOR UPDATE
 """,
            answer.id(),
            answer.question(),
            answer.type().name(),
            snapshot,
            owner);
    if (saved != 1) throw new AccessDeniedException("Access expired");
    return answer;
  }

  private void checkOwner(UUID owner) {
    if (!owner.equals(access.requireAnalyst())) throw new AccessDeniedException("Access expired");
  }

  record Summary(UUID id, String question, Kind type, Instant savedAt) {}

  record History(List<Summary> items, UUID nextCursor) {}

  private static final int PAGE_SIZE = 20;

  History history(UUID cursor) {
    UUID owner = access.requireAnalyst();
    // A foreign or unknown cursor resolves to NULL and yields an empty page.
    var items =
        db.query(
            """
        SELECT answer_id, question, answer_type, saved_at
        FROM answer_history
        WHERE owner_id = ? AND position_id < CASE WHEN CAST(? AS uuid) IS NULL
            THEN ?
            ELSE (SELECT position_id FROM answer_history WHERE owner_id = ? AND answer_id = ?)
        END
        ORDER BY position_id DESC LIMIT ?
        """,
            (rs, n) -> {
              var time = rs.getTimestamp("saved_at");
              return new Summary(
                  rs.getObject("answer_id", UUID.class),
                  rs.getString("question"),
                  Kind.valueOf(rs.getString("answer_type")),
                  time == null ? null : time.toInstant());
            },
            owner,
            cursor,
            Long.MAX_VALUE,
            owner,
            cursor,
            PAGE_SIZE + 1);
    if (items.size() <= PAGE_SIZE) return new History(items, null);
    return new History(items.subList(0, PAGE_SIZE), items.get(PAGE_SIZE - 1).id());
  }

  Answer read(UUID id) {
    UUID owner = access.requireAnalyst();
    return db
        .query(
            """
 SELECT snapshot FROM answer_history WHERE owner_id = ? AND answer_id = ?
 """,
            (rs, n) -> json.readValue(rs.getString(1), Answer.class),
            owner,
            id)
        .stream()
        .findFirst()
        .orElseThrow(() -> new Failure(HttpStatus.NOT_FOUND, "Resource not found."));
  }
}
