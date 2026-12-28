package com.meetmehta.insightflow.workspace.internal;

import com.meetmehta.insightflow.execution.api.QueryExecutor;
import com.meetmehta.insightflow.generation.api.SqlGenerator;
import com.meetmehta.insightflow.generation.api.SqlGenerator.*;
import com.meetmehta.insightflow.validation.api.SqlValidator;
import com.meetmehta.insightflow.workspace.internal.QuestionService.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

@Service
final class Analysis {
  private static final int MAX_CHECKS = 3;
  private final SqlGenerator generator;
  private final SqlValidator validator;
  private final QueryExecutor executor;
  private final ObjectMapper json;
  private final boolean synthetic;
  private static final Set<String> SUMMARY_TYPES =
      Set.of(
          "int2",
          "int4",
          "int8",
          "float4",
          "float8",
          "numeric",
          "date",
          "timestamp",
          "timestamptz");

  Analysis(
      SqlGenerator generator,
      SqlValidator validator,
      QueryExecutor executor,
      ObjectMapper json,
      @Value("${analytics.synthetic:false}") boolean synthetic) {
    this.synthetic = synthetic;
    this.generator = generator;
    this.validator = validator;
    this.executor = executor;
    this.json = json;
  }

  Result calculate(UUID id, String question, Investigations.Job job, Turn turn) {
    var answers = new ArrayList<Answer>();
    var observations = new ArrayList<Observation>();
    var attempted = new ArrayList<Candidate>();
    boolean repaired = false;
    Candidate previous = null;
    Correction correction = null;
    // Each iteration either ends, adds one check, or spends the single repair.
    // Three checks + one repair + one final decision bound generation to five calls.
    while (true) {
      var generated =
          generator.generate(question, previous, correction, List.copyOf(observations), turn);
      if (generated instanceof Explanation explanation)
        return new Notice(id, question, Kind.EXPLANATION, null, explanation.text());
      if (generated instanceof Clarification ask) {
        if (answers.isEmpty())
          return new Notice(id, question, Kind.CLARIFICATION, ask.question(), null);
        return conclude(answers, "CLARIFICATION", ask.question());
      }
      if (generated instanceof Stop stop) {
        if ("REVIEW_FAILED".equals(stop.reason())) return conclude(answers, stop.reason(), null);
        boolean omitted = observations.getLast().summary() == null;
        return conclude(
            answers,
            omitted || stop.gap() != null ? "INSUFFICIENT" : stop.reason(),
            null,
            Findings.resolve(stop, observations, answers));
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
            null,
            null,
            null);
      if (generated == SqlGenerator.InputFailure.GLOSSARY_UNAVAILABLE)
        throw new Failure(
            HttpStatus.SERVICE_UNAVAILABLE, "The shared glossary is unavailable. Try again.");
      // A well-formed response can still violate the review protocol, for example
      // by proposing a dependent query without identifying its parent.
      if (!answers.isEmpty()
          && correction == null
          && generated instanceof SqlGenerator.ModelFailure invalid
          && invalid.reason()
              == com.meetmehta.insightflow.model.api.ModelGateway.Reason.INVALID_OUTPUT)
        return conclude(answers, "REVIEW_FAILED", null);
      if (generated instanceof SqlGenerator.ModelFailure limited
          && limited.reason()
              == com.meetmehta.insightflow.model.api.ModelGateway.Reason.RATE_LIMITED)
        throw new Failure(
            HttpStatus.TOO_MANY_REQUESTS, "The AI request limit was reached. Try again later.");
      if (generated instanceof SqlGenerator.ModelFailure failure
          && failure.reason()
              == com.meetmehta.insightflow.model.api.ModelGateway.Reason.UNAVAILABLE)
        throw new Failure(
            HttpStatus.SERVICE_UNAVAILABLE,
            "The AI service is temporarily unavailable. Please retry in a moment.");
      if (generated instanceof SqlGenerator.ModelFailure)
        throw new Failure(
            HttpStatus.BAD_GATEWAY, "The model could not generate a query. Try again.");
      if (!(generated instanceof SqlGenerator.Candidate candidate))
        throw new Failure(HttpStatus.SERVICE_UNAVAILABLE, "The analytics schema is unavailable.");

      if (answers.size() == MAX_CHECKS) return conclude(answers, "BUDGET", null);
      int number = answers.size() + 1;
      String suffix = candidate.check() == null ? "" : "_" + number;
      job.stage("VALIDATING" + suffix);
      var validation = validator.validate(candidate);
      if (validation == SqlValidator.Rejection.SCHEMA_UNAVAILABLE)
        throw new Failure(HttpStatus.SERVICE_UNAVAILABLE, "The analytics schema is unavailable.");
      if (validation instanceof SqlValidator.ValidatedQuery
          && attempted.stream()
              .anyMatch(
                  c ->
                      c.sql().strip().equals(candidate.sql().strip())
                          && c.parameters().equals(candidate.parameters()))) {
        if (correction != null && !answers.isEmpty())
          return failedCheck(answers, "REPAIR_FAILED", candidate.check());
        if (correction != null)
          throw new Failure(
              HttpStatus.UNPROCESSABLE_CONTENT,
              "The correction repeated the failed query. No rows were returned.");
        return conclude(answers, "REPEATED", null);
      }
      attempted.add(candidate);
      previous = candidate;
      if (validation instanceof SqlValidator.Rejection rejection) {
        correction =
            switch (rejection) {
              case JOIN_ERROR -> Correction.JOIN;
              case COLUMN_ERROR -> Correction.COLUMN;
              case TYPE_MISMATCH -> Correction.TYPE;
              case GROUPING_ERROR -> Correction.GROUPING;
              default -> null;
            };
        if (!answers.isEmpty()
            && (repaired || correction == null)
            && switch (rejection) {
              case JOIN_ERROR,
                  COLUMN_ERROR,
                  TYPE_MISMATCH,
                  GROUPING_ERROR,
                  INVALID_SYNTAX,
                  PARAMETER_MISMATCH ->
                  true;
              default -> false;
            }) return failedCheck(answers, "VALIDATION_FAILED", candidate.check());
        if (repaired || correction == null)
          throw new Failure(
              HttpStatus.UNPROCESSABLE_CONTENT,
              !answers.isEmpty()
                  ? "A follow-up query failed validation. Investigation stopped."
                  : repaired
                      ? "The corrected query failed validation. No rows were returned."
                      : "The generated query failed validation. No query was run.");
      } else {
        var query = (SqlValidator.ValidatedQuery) validation;
        if (!observations.isEmpty()
            && observations.getLast().summary() == null
            && !query.aggregate()) return conclude(answers, "INSUFFICIENT", null);
        job.stage("EXECUTING" + suffix);
        var result = executor.execute(query);
        if (result instanceof QueryExecutor.Table table) {
          var answer = answer(id, question, candidate, query, table);
          if (candidate.check() == null) return answer;
          answers.add(answer);
          if (table.rows().isEmpty()) return conclude(answers, "EMPTY", null);
          if (!synthetic) return conclude(answers, "INSUFFICIENT", null);
          observations.add(observe(number, answer, query.aggregate()));
          if (number == MAX_CHECKS && observations.getLast().summary() == null)
            return conclude(answers, "BUDGET", null);
          correction = null;
          job.stage("REVIEWING" + suffix);
          continue;
        }
        if (result == QueryExecutor.Failure.TIMEOUT)
          throw new Failure(
              HttpStatus.GATEWAY_TIMEOUT, "The query exceeded 30 seconds. Narrow the question.");
        correction =
            switch ((QueryExecutor.Failure) result) {
              case MISSING_OBJECT -> Correction.SCHEMA;
              case DIVISION_BY_ZERO -> Correction.DENOMINATOR;
              default -> null;
            };
        if (!answers.isEmpty()
            && (repaired || correction == null)
            && switch ((QueryExecutor.Failure) result) {
              case MISSING_OBJECT, DIVISION_BY_ZERO, UNSUPPORTED_TYPE, EXECUTION_FAILED -> true;
              default -> false;
            }) return failedCheck(answers, "EXECUTION_FAILED", candidate.check());
        if (repaired || correction == null)
          throw new Failure(
              HttpStatus.SERVICE_UNAVAILABLE,
              "The query could not be completed. No rows were returned.");
      }
      repaired = true;
      job.stage("CORRECTING" + suffix);
    }
  }

  private static Answer failedCheck(List<Answer> answers, String reason, Check check) {
    var limitations = List.of("Unverified check objective — " + check.purpose());
    return conclude(answers, reason, null, new Findings(List.of(), null, limitations));
  }

  private static Answer conclude(List<Answer> answers, String reason, String clarification) {
    return conclude(answers, reason, clarification, null);
  }

  private static Answer conclude(
      List<Answer> answers, String reason, String clarification, Findings findings) {
    return answers
        .getFirst()
        .conclude(reason, clarification, answers.subList(1, answers.size()), findings);
  }

  private Observation observe(int number, Answer answer, boolean aggregate) {
    String omitted;

    if (answer.truncated()) omitted = "TRUNCATED";
    else if (answer.rows().size() > 10 || answer.columns().size() > 8) omitted = "SIZE";
    else if (!aggregate
        || answer.columns().stream().anyMatch(c -> !SUMMARY_TYPES.contains(c.postgresType())))
      omitted = "UNSUPPORTED";
    else {
      var compact =
          new SqlGenerator.Summary(
              answer.columns().stream().map(QueryExecutor.Column::label).toList(), answer.rows());
      var full =
          new Observation(
              number, answer.check().purpose(), answer.rows().size(), false, null, compact);
      if (json.writeValueAsBytes(full).length <= 4096) return full;
      omitted = "SIZE";
    }
    return new Observation(
        number, answer.check().purpose(), answer.rows().size(), answer.truncated(), omitted, null);
  }

  private static Answer answer(
      UUID id,
      String question,
      Candidate candidate,
      SqlValidator.ValidatedQuery query,
      QueryExecutor.Table table) {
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
        ChartAnalyzer.analyze(table.columns(), rows, table.truncated()),
        candidate.check(),
        null);
  }
}
