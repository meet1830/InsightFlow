package com.meetmehta.insightflow.workspace.internal;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.meetmehta.insightflow.execution.api.QueryExecutor;
import com.meetmehta.insightflow.generation.api.SqlGenerator;
import com.meetmehta.insightflow.glossary.api.GlossaryLookup.Definition;
import com.meetmehta.insightflow.glossary.api.GlossaryWriter;
import com.meetmehta.insightflow.identity.api.Access;
import com.meetmehta.insightflow.usage.api.UsageLimits;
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
  private final UsageLimits limits;
  private final boolean synthetic;

  private final TransactionTemplate transactions;
  private final Access access;
  private final GlossaryWriter glossary;
  private final Analysis analysis;
  private final JdbcTemplate db;
  private final ObjectMapper json;
  private final Investigations runs;

  QuestionService(
      TransactionTemplate transactions,
      Access access,
      GlossaryWriter glossary,
      Analysis analysis,
      JdbcTemplate db,
      ObjectMapper json,
      Investigations runs,
      UsageLimits limits,
      @org.springframework.beans.factory.annotation.Value("${analytics.synthetic:false}")
          boolean synthetic) {
    this.limits = limits;
    this.synthetic = synthetic;
    this.runs = runs;
    this.transactions = transactions;
    this.access = access;
    this.glossary = glossary;
    this.analysis = analysis;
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
      @com.fasterxml.jackson.annotation.JsonIgnore Conversation.Memory memory,
      @JsonUnwrapped Result result) {
    @com.fasterxml.jackson.annotation.JsonProperty("changes")
    List<String> changes() {
      return memory == null ? List.of() : memory.changes();
    }
  }

  private record Attempt(UUID id, int version, String question, Integer parent) {}

  record Binding(String type, String value) {}

  enum Kind {
    EXPLANATION,
    TABLE,
    DEFINITION,
    CLARIFICATION,
    FAILED,
    UNCONFIRMED
  }

  record Investigation(
      String stop, String clarification, List<Answer> following, Findings findings) {}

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
      ChartAnalyzer.Chart chart,
      SqlGenerator.Check check,
      Investigation investigation)
      implements Result {
    Answer {
      // F010 snapshots predate glossary retrieval.
      if (type == null) type = Kind.TABLE;
      if (definitions == null) definitions = List.of();
    }

    Answer conclude(String stop, String clarification, List<Answer> following, Findings findings) {
      return new Answer(
          id,
          question,
          type,
          definitions,
          sql,
          parameters,
          assumptions,
          columns,
          rows,
          truncated,
          clarificationPoints,
          proposal,
          chart,
          check,
          new Investigation(stop, clarification, List.copyOf(following), findings));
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
    return submit(null, 0, 0, question, false);
  }

  Version submit(UUID id, int expected, int base, String question, boolean reply) {
    long start = System.nanoTime();
    UUID owner = access.requireAnalyst();
    if (question != null && question.isBlank())
      throw new Failure(HttpStatus.BAD_REQUEST, "Enter a question.");
    Attempt attempt;
    try {
      // Roll back the version on quota denial before starting any work.
      attempt = transactions.execute(tx -> begin(owner, id, expected, base, question, reply));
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
          var conversation = new Conversation(json, attempt.question());
          if (attempt.parent() != null) {
            var parent = read(attempt.id(), attempt.parent());
            Integer source = parent.memory() == null ? null : parent.memory().source();
            conversation.resume(
                parent, source == null ? parent : read(attempt.id(), source), synthetic);
          }
          Result result =
              conversation.clarification() == null
                  ? analysis.calculate(attempt.id(), attempt.question(), job, conversation.turn())
                  : new Notice(
                      attempt.id(),
                      attempt.question(),
                      Kind.CLARIFICATION,
                      conversation.clarification(),
                      null);
          String context = json.writeValueAsString(conversation.finish(result));
          if (result instanceof Answer answer)
            finish(
                owner, attempt, answer.type(), json.writeValueAsString(answer), null, context, job);
          else if (result instanceof Notice notice)
            finish(
                owner,
                attempt,
                notice.type(),
                null,
                notice.type() == Kind.EXPLANATION ? notice.detail() : notice.clarification(),
                context,
                job);
        });
    return new Version(
        attempt.version(),
        attempt.version(),
        null,
        new Investigations.Progress("QUEUED", null, 0),
        null,
        new Notice(attempt.id(), attempt.question(), Kind.UNCONFIRMED, null, null));
  }

  private Attempt begin(
      UUID owner, UUID id, int expected, int base, String question, boolean reply) {
    Integer parent = null;
    lockAnalyst(owner);
    if (id == null) {
      id = UUID.randomUUID();
      db.update("INSERT INTO conversation (id,owner_id,latest_version) VALUES (?,?,1)", id, owner);
    } else {
      // The head guards against stale tabs. The selected answer determines analytical context.
      var current =
          db
              .query(
                  """
          SELECT c.id, c.latest_version, h.question,head.run_state,h.reply_to,h.answer_type
          FROM conversation c JOIN answer_history head
          ON head.conversation_id=c.id AND head.version=c.latest_version
          JOIN answer_history h ON h.conversation_id=c.id AND h.version=?
          WHERE c.id=? AND c.owner_id=?
          """,
                  (rs, n) -> {
                    if (Investigations.active(rs.getString(4)))
                      throw new Failure(
                          HttpStatus.CONFLICT, "Wait for this investigation or cancel it first.");
                    if (reply
                        && Set.of("FAILED", "UNCONFIRMED").contains(rs.getString("answer_type")))
                      throw new Failure(
                          HttpStatus.CONFLICT, "Retry or edit this incomplete answer.");
                    return new Attempt(
                        rs.getObject(1, UUID.class),
                        rs.getInt(2),
                        rs.getString(3),
                        rs.getObject("reply_to", Integer.class));
                  },
                  base,
                  id,
                  owner)
              .stream()
              .findFirst()
              .orElseThrow(QuestionService::missing);
      if (current.version() != expected)
        throw new Failure(
            HttpStatus.CONFLICT,
            "This conversation changed. Reopen it before replying, retrying or editing.");
      if (question == null) question = current.question();
      parent = reply ? Integer.valueOf(base) : current.parent();
      db.update(
          "UPDATE conversation SET latest_version=latest_version+1 WHERE id=? AND owner_id=?",
          id,
          owner);
    }
    var attempt = new Attempt(id, expected + 1, question.strip(), parent);
    db.update(
        """
        INSERT INTO answer_history (owner_id,answer_id,conversation_id,version,question,answer_type,run_state,reply_to)
        VALUES (?,?,?,?,?,'UNCONFIRMED','QUEUED',?)
        """,
        owner,
        expected == 0 ? id : UUID.randomUUID(),
        id,
        attempt.version(),
        attempt.question(),
        parent);
    switch (limits.question(owner)) {
      case PERSONAL ->
          throw new Failure(
              HttpStatus.TOO_MANY_REQUESTS,
              "You reached 50 questions today. Try again after midnight Pacific time.");
      case SHARED ->
          throw new Failure(
              HttpStatus.TOO_MANY_REQUESTS,
              "The demo reached 250 questions today. Try again after midnight Pacific time.");
      case MODEL ->
          throw new Failure(
              HttpStatus.TOO_MANY_REQUESTS,
              "The daily AI allowance is exhausted. Try again after midnight Pacific time.");
      case ALLOWED -> {}
    }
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
            return new Version(
                expected, expected, decision.name(), current.progress(), current.memory(), answer);
          });
    } catch (GlossaryWriter.Changed conflict) {
      throw new Failure(
          HttpStatus.CONFLICT,
          "The glossary changed. Retry the question to review the latest wording.");
    }
  }

  private void finish(
      UUID owner,
      Attempt attempt,
      Kind kind,
      String snapshot,
      String message,
      String context,
      Investigations.Job job) {
    job.stage("SAVING");
    if (!owner.equals(access.requireAnalyst())) throw new AccessDeniedException("Access expired");
    // Late completions can only finish their own version. Retirement wins if it locks first.
    int saved =
        db.update(
            """
        UPDATE answer_history SET run_state='COMPLETED',stage=NULL,revision=revision+1,answer_type=?,snapshot=CAST(? AS json),message=?,conversation_context=CAST(? AS json)
        WHERE conversation_id=? AND version=? AND run_state='RUNNING'
        AND owner_id=(SELECT id FROM membership WHERE id=? AND active AND analyst FOR UPDATE)
        """,
            kind.name(),
            snapshot,
            message,
            context,
            attempt.id(),
            attempt.version(),
            owner);
    if (saved != 1) throw new AccessDeniedException("Access expired");
  }

  private static Failure missing() {
    return new Failure(HttpStatus.NOT_FOUND, "Resource not found.");
  }

  record Summary(
      UUID id, String question, Integer matchVersion, Kind type, String state, Instant savedAt) {}

  private record Entry(Summary summary, UUID cursor) {}

  record History(List<Summary> items, UUID nextCursor) {}

  private static final int PAGE_SIZE = 20;

  History history(UUID cursor, String query) {
    UUID owner = access.requireAnalyst();
    // A foreign or unknown cursor resolves to NULL and yields an empty page.
    // Pick one matching version before paging so older matches cannot reappear.
    String candidates =
        query.isEmpty()
            ? """
        SELECT h.answer_id, h.conversation_id, h.question, h.answer_type, h.run_state, h.saved_at, h.position_id, h.version
        FROM answer_history h JOIN conversation c ON c.id=h.conversation_id AND c.latest_version=h.version
        WHERE h.owner_id = ?
        """
            : """
        SELECT DISTINCT ON (conversation_id) answer_id, conversation_id, question, answer_type, run_state, saved_at, position_id, version
        FROM answer_history
        WHERE owner_id = ? AND strpos(lower(question), lower(?)) > 0
        ORDER BY conversation_id, version DESC
        """;
    var args = new java.util.ArrayList<Object>();
    args.add(owner);
    if (!query.isEmpty()) args.add(query);
    java.util.Collections.addAll(args, cursor, Long.MAX_VALUE, owner, cursor, PAGE_SIZE + 1);
    var items =
        db.query(
            """
        WITH matches AS (%s)
        SELECT answer_id, conversation_id, question, answer_type, run_state, saved_at, version
        FROM matches WHERE position_id < CASE WHEN CAST(? AS uuid) IS NULL
            THEN ?
            ELSE (SELECT position_id FROM answer_history WHERE owner_id = ? AND answer_id = ?)
        END
        ORDER BY position_id DESC LIMIT ?
        """
                .formatted(candidates),
            (rs, n) -> {
              var time = rs.getTimestamp("saved_at");
              return new Entry(
                  new Summary(
                      rs.getObject("conversation_id", UUID.class),
                      rs.getString("question"),
                      query.isEmpty() ? null : rs.getInt("version"),
                      Kind.valueOf(rs.getString("answer_type")),
                      rs.getString("run_state"),
                      time == null ? null : time.toInstant()),
                  rs.getObject("answer_id", UUID.class));
            },
            args.toArray());
    var summaries = items.stream().limit(PAGE_SIZE).map(Entry::summary).toList();
    return new History(
        summaries, items.size() > PAGE_SIZE ? items.get(PAGE_SIZE - 1).cursor() : null);
  }

  // Entry n-1 is the immutable parent of version n. Zero denotes a root question.
  List<Integer> branches(UUID id) {
    var parents =
        db.queryForList(
            """
        SELECT coalesce(reply_to,0) FROM answer_history
        WHERE conversation_id=? AND owner_id=? ORDER BY version
        """,
            Integer.class,
            id,
            access.requireAnalyst());
    if (parents.isEmpty()) throw missing();
    return parents;
  }

  Version read(UUID id, Integer version) {
    UUID owner = access.requireAnalyst();
    return db
        .query(
            """
          SELECT h.version,c.latest_version,h.question,h.answer_type,h.message,h.snapshot,h.glossary_decision,h.run_state,h.stage,h.revision,h.conversation_context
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
                    case FAILED, UNCONFIRMED, EXPLANATION ->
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
                  rs.getString("conversation_context") == null
                      ? null
                      : json.readValue(
                          rs.getString("conversation_context"), Conversation.Memory.class),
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
