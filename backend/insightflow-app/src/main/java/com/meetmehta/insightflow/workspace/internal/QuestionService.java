package com.meetmehta.insightflow.workspace.internal;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.meetmehta.insightflow.execution.api.QueryExecutor;
import com.meetmehta.insightflow.generation.api.SqlGenerator;
import com.meetmehta.insightflow.generation.api.SqlGenerator.Correction;
import com.meetmehta.insightflow.glossary.api.GlossaryLookup.Definition;
import com.meetmehta.insightflow.glossary.api.GlossaryWriter;
import com.meetmehta.insightflow.identity.api.Access;
import com.meetmehta.insightflow.validation.api.SqlValidator;
import java.time.Instant;
import java.util.*;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

@Service
class QuestionService {
  private final TransactionTemplate transactions;
  private final Access access;
  private final GlossaryWriter glossary;
  private final SqlGenerator generator;
  private final SqlValidator validator;
  private final QueryExecutor executor;
  private final JdbcTemplate db;
  private final ObjectMapper json;
  private final Investigations runs;

  QuestionService(
      TransactionTemplate transactions,
      Access access,
      GlossaryWriter glossary,
      SqlGenerator generator,
      SqlValidator validator,
      QueryExecutor executor,
      JdbcTemplate db,
      ObjectMapper json,
      Investigations runs) {
    this.runs = runs;
    this.transactions = transactions;
    this.access = access;
    this.glossary = glossary;
    this.generator = generator;
    this.validator = validator;
    this.executor = executor;
    this.db = db;
    this.json = json;
  }

  sealed interface Result permits Answer, Notice {}

  record Notice(UUID id, String question, Kind type, String clarification, String detail)
      implements Result {}

  enum Decision {
    USE_ONCE,
    ADD,
    REPLACE
  }

  record Version(
      int version,
      int latestVersion,
      String glossaryDecision,
      Investigations.Progress progress,
      @JsonUnwrapped Result result) {}

  private record Attempt(UUID id, int version, String question) {}

  record Binding(String type, String value) {}

  enum Kind {
    TABLE,
    DEFINITION,
    CLARIFICATION,
    FAILED,
    UNCONFIRMED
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
      Boolean truncated,
      List<String> clarificationPoints,
      GlossaryWriter.Proposal proposal,
      ChartAnalyzer.Chart chart)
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
    UUID conversationId;
    int version;

    Failure(HttpStatus status, String message) {
      super(message);
      this.status = status;
    }
  }

  Version ask(String question) {
    return submit(null, 0, question);
  }

  Version submit(UUID id, int expected, String question) {
    long start = System.nanoTime();
    UUID owner = access.requireAnalyst();
    if (question != null && question.isBlank())
      throw new Failure(HttpStatus.BAD_REQUEST, "Enter a question.");
    Attempt attempt;
    try {
      // Commit the question before calling any external dependency.
      attempt = transactions.execute(tx -> begin(owner, id, expected, question));
    } catch (DataAccessException e) {
      throw new Failure(
          HttpStatus.SERVICE_UNAVAILABLE, "Could not save the question. No analysis was started.");
    }
    runs.submit(
        owner,
        new Investigations.Key(attempt.id(), attempt.version()),
        start,
        job -> {
          job.stage("GENERATING");
          Result result = calculate(attempt.id(), attempt.question(), job);
          if (result instanceof Answer answer)
            finish(owner, attempt, answer.type(), json.writeValueAsString(answer), null, job);
          else
            finish(
                owner, attempt, Kind.CLARIFICATION, null, ((Notice) result).clarification(), job);
        });
    return new Version(
        attempt.version(),
        attempt.version(),
        null,
        new Investigations.Progress("QUEUED", null, 0),
        new Notice(attempt.id(), attempt.question(), Kind.UNCONFIRMED, null, null));
  }

  private Attempt begin(UUID owner, UUID id, int expected, String question) {
    lockAnalyst(owner);
    if (id == null) {
      id = UUID.randomUUID();
      db.update("INSERT INTO conversation (id,owner_id,latest_version) VALUES (?,?,1)", id, owner);
    } else {
      var current =
          db
              .query(
                  """
          SELECT c.id, h.version, h.question,h.run_state FROM conversation c JOIN answer_history h
          ON h.conversation_id=c.id AND h.version=c.latest_version
          WHERE c.id=? AND c.owner_id=?
          """,
                  (rs, n) -> {
                    if (Investigations.active(rs.getString(4)))
                      throw new Failure(
                          HttpStatus.CONFLICT, "Wait for this investigation or cancel it first.");
                    return new Attempt(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3));
                  },
                  id,
                  owner)
              .stream()
              .findFirst()
              .orElseThrow(QuestionService::missing);
      if (current.version() != expected)
        throw new Failure(
            HttpStatus.CONFLICT,
            "This conversation changed. Reopen it before retrying or editing.");
      if (question == null) question = current.question();
      db.update(
          "UPDATE conversation SET latest_version=latest_version+1 WHERE id=? AND owner_id=?",
          id,
          owner);
    }
    var attempt = new Attempt(id, expected + 1, question.strip());
    db.update(
        """
        INSERT INTO answer_history (owner_id,answer_id,conversation_id,version,question,answer_type,run_state)
        VALUES (?,?,?,?,?,'UNCONFIRMED','QUEUED')
        """,
        owner,
        expected == 0 ? id : UUID.randomUUID(),
        id,
        attempt.version(),
        attempt.question());
    return attempt;
  }

  private void lockAnalyst(UUID owner) {
    if (db.queryForList(
            "SELECT id FROM membership WHERE id=? AND active AND analyst FOR UPDATE",
            UUID.class,
            owner)
        .isEmpty()) throw new AccessDeniedException("Access expired");
  }

  Version decide(UUID id, int expected, Decision decision) {
    UUID owner = access.requireAnalyst();
    try {
      return transactions.execute(
          tx -> {
            // Serialize with retirement, edits, retries and competing decisions.
            lockAnalyst(owner);
            Version current = read(id, null);
            if (current.version() != expected
                || current.glossaryDecision() != null
                || !(current.result() instanceof Answer answer)
                || answer.proposal() == null)
              throw new Failure(
                  HttpStatus.CONFLICT, "This offer is unavailable. Reopen the conversation.");
            var proposal = answer.proposal();
            if (decision != Decision.USE_ONCE) {
              if ((proposal.previous() == null) != (decision == Decision.ADD))
                throw new Failure(HttpStatus.BAD_REQUEST, "Review the proposed glossary change.");
              glossary.confirm(proposal);
            }
            int changed =
                db.update(
                    """
          UPDATE answer_history SET glossary_decision=?
          WHERE owner_id=? AND conversation_id=? AND version=? AND glossary_decision IS NULL
          """,
                    decision.name(),
                    owner,
                    id,
                    expected);
            if (changed != 1) throw new Failure(HttpStatus.CONFLICT, "Reopen the conversation.");
            return new Version(expected, expected, decision.name(), current.progress(), answer);
          });
    } catch (GlossaryWriter.Changed conflict) {
      throw new Failure(
          HttpStatus.CONFLICT,
          "The glossary changed. Retry the question to review the latest wording.");
    }
  }

  private Result calculate(UUID id, String question, Investigations.Job job) {
    return attempt(id, question, job, generator.generate(question.strip()), null);
  }

  private Result correct(
      UUID id,
      String question,
      Investigations.Job job,
      SqlGenerator.Candidate candidate,
      Correction reason) {
    job.stage("CORRECTING");
    return attempt(
        id, question, job, generator.correct(question.strip(), candidate, reason), candidate);
  }

  private Result attempt(
      UUID id,
      String question,
      Investigations.Job job,
      SqlGenerator.Outcome generated,
      SqlGenerator.Candidate previous) {
    if (generated instanceof SqlGenerator.Clarification followUp) {
      return new Notice(id, question, Kind.CLARIFICATION, followUp.question(), null);
    }
    if (generated instanceof SqlGenerator.DefinitionAnswer meaning)
      return new Answer(
          id,
          question.strip(),
          Kind.DEFINITION,
          meaning.definitions(),
          null,
          null,
          null,
          null,
          null,
          null,
          null,
          null,
          null);
    if (generated == SqlGenerator.InputFailure.GLOSSARY_UNAVAILABLE)
      throw new Failure(
          HttpStatus.SERVICE_UNAVAILABLE, "The shared glossary is unavailable. Try again.");
    if (generated instanceof SqlGenerator.ModelFailure failure
        && failure.reason() == com.meetmehta.insightflow.model.api.ModelGateway.Reason.UNAVAILABLE)
      throw new Failure(
          HttpStatus.SERVICE_UNAVAILABLE,
          "The AI service is temporarily unavailable. Please retry in a moment.");
    if (generated instanceof SqlGenerator.ModelFailure)
      throw new Failure(HttpStatus.BAD_GATEWAY, "The model could not generate a query. Try again.");
    if (!(generated instanceof SqlGenerator.Candidate candidate))
      throw new Failure(HttpStatus.SERVICE_UNAVAILABLE, "The analytics schema is unavailable.");
    job.stage("VALIDATING");
    var validation = validator.validate(candidate);
    if (validation == SqlValidator.Rejection.SCHEMA_UNAVAILABLE)
      throw new Failure(HttpStatus.SERVICE_UNAVAILABLE, "The analytics schema is unavailable.");
    if (previous == null && validation instanceof SqlValidator.Rejection rejection) {
      Correction reason =
          switch (rejection) {
            case COLUMN_ERROR -> Correction.COLUMN;
            case TYPE_MISMATCH -> Correction.TYPE;
            case GROUPING_ERROR -> Correction.GROUPING;
            default -> null;
          };
      if (reason != null) return correct(id, question, job, candidate, reason);
    }
    if (!(validation instanceof SqlValidator.ValidatedQuery query))
      throw new Failure(
          HttpStatus.UNPROCESSABLE_CONTENT,
          previous == null
              ? "The generated query failed validation. No query was run."
              : "The corrected query failed validation. No rows were returned.");
    if (previous != null
        && previous.sql().equals(candidate.sql())
        && previous.parameters().equals(candidate.parameters()))
      throw new Failure(
          HttpStatus.UNPROCESSABLE_CONTENT,
          "The correction repeated the failed query. No rows were returned.");
    job.stage("EXECUTING");
    var result = executor.execute(query);
    if (previous == null) {
      if (result == QueryExecutor.Failure.MISSING_OBJECT)
        return correct(id, question, job, candidate, Correction.SCHEMA);
      if (result == QueryExecutor.Failure.DIVISION_BY_ZERO)
        return correct(id, question, job, candidate, Correction.DENOMINATOR);
    }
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
    return new Answer(
        id,
        question.strip(),
        Kind.TABLE,
        candidate.definitions(),
        query.sql(),
        bindings,
        candidate.assumptions(),
        table.columns(),
        rows,
        table.truncated(),
        candidate.clarificationPoints(),
        candidate.proposal(),
        ChartAnalyzer.analyze(table.columns(), rows, table.truncated()));
  }

  private void finish(
      UUID owner,
      Attempt attempt,
      Kind kind,
      String snapshot,
      String message,
      Investigations.Job job) {
    job.stage("SAVING");
    if (!owner.equals(access.requireAnalyst())) throw new AccessDeniedException("Access expired");
    // Late completions can only finish their own version. Retirement wins if it locks first.
    int saved =
        db.update(
            """
        UPDATE answer_history SET run_state='COMPLETED',stage=NULL,revision=revision+1,answer_type=?,snapshot=CAST(? AS json),message=?
        WHERE conversation_id=? AND version=? AND run_state='RUNNING'
        AND owner_id=(SELECT id FROM membership WHERE id=? AND active AND analyst FOR UPDATE)
        """,
            kind.name(),
            snapshot,
            message,
            attempt.id(),
            attempt.version(),
            owner);
    if (saved != 1) throw new AccessDeniedException("Access expired");
  }

  private static Failure missing() {
    return new Failure(HttpStatus.NOT_FOUND, "Resource not found.");
  }

  record Summary(UUID id, String question, Kind type, String state, Instant savedAt) {}

  private record Entry(Summary summary, UUID cursor) {}

  record History(List<Summary> items, UUID nextCursor) {}

  private static final int PAGE_SIZE = 20;

  History history(UUID cursor) {
    UUID owner = access.requireAnalyst();
    // A foreign or unknown cursor resolves to NULL and yields an empty page.
    var items =
        db.query(
            """
        SELECT h.answer_id, h.conversation_id, h.question, h.answer_type,h.run_state, h.saved_at
        FROM answer_history h JOIN conversation c ON c.id=h.conversation_id AND c.latest_version=h.version
        WHERE h.owner_id = ? AND position_id < CASE WHEN CAST(? AS uuid) IS NULL
            THEN ?
            ELSE (SELECT position_id FROM answer_history WHERE owner_id = ? AND answer_id = ?)
        END
        ORDER BY position_id DESC LIMIT ?
        """,
            (rs, n) -> {
              var time = rs.getTimestamp("saved_at");
              return new Entry(
                  new Summary(
                      rs.getObject("conversation_id", UUID.class),
                      rs.getString("question"),
                      Kind.valueOf(rs.getString("answer_type")),
                      rs.getString("run_state"),
                      time == null ? null : time.toInstant()),
                  rs.getObject("answer_id", UUID.class));
            },
            owner,
            cursor,
            Long.MAX_VALUE,
            owner,
            cursor,
            PAGE_SIZE + 1);
    var summaries = items.stream().limit(PAGE_SIZE).map(Entry::summary).toList();
    return new History(
        summaries, items.size() > PAGE_SIZE ? items.get(PAGE_SIZE - 1).cursor() : null);
  }

  Version read(UUID id, Integer version) {
    UUID owner = access.requireAnalyst();
    return db
        .query(
            """
          SELECT h.version,c.latest_version,h.question,h.answer_type,h.message,h.snapshot,h.glossary_decision,h.run_state,h.stage,h.revision
          FROM conversation c JOIN answer_history h ON h.conversation_id=c.id
          WHERE c.owner_id=? AND c.id=? AND h.version=coalesce(?,c.latest_version)
          """,
            (rs, n) -> {
              Kind type = Kind.valueOf(rs.getString("answer_type"));
              String message = rs.getString("message");
              Result result =
                  switch (type) {
                    case TABLE, DEFINITION ->
                        json.readValue(rs.getString("snapshot"), Answer.class);
                    case CLARIFICATION ->
                        new Notice(id, rs.getString("question"), type, message, null);
                    case FAILED, UNCONFIRMED ->
                        new Notice(id, rs.getString("question"), type, null, message);
                  };
              return new Version(
                  rs.getInt("version"),
                  rs.getInt("latest_version"),
                  rs.getString("glossary_decision"),
                  rs.getString("run_state") == null
                      ? null
                      : new Investigations.Progress(
                          rs.getString("run_state"), rs.getString("stage"), rs.getLong("revision")),
                  result);
            },
            owner,
            id,
            version)
        .stream()
        .findFirst()
        .orElseThrow(QuestionService::missing);
  }
}
