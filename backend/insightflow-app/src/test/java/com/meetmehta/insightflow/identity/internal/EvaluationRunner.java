package com.meetmehta.insightflow.identity.internal;

import static com.meetmehta.insightflow.identity.internal.EvaluationCases.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.meetmehta.insightflow.DatabaseTest;
import com.meetmehta.insightflow.execution.api.QueryExecutor;
import com.meetmehta.insightflow.model.api.ModelGateway;
import com.meetmehta.insightflow.validation.api.SqlValidator;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.*;

abstract class EvaluationRunner extends DatabaseTest {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired JdbcTemplate db;
  @Autowired TeamAccess access;

  @Autowired
  @Qualifier("analyticsPool")
  DataSource analytics;

  @Value("${identity.issuer}")
  String issuer;

  @Value("${model.text}")
  String model;

  @Value("${GEMINI_API_KEY:}")
  String key;

  @MockitoSpyBean ModelGateway gateway;
  @MockitoSpyBean QueryExecutor executor;
  @MockitoSpyBean SqlValidator validator;

  private void observe(EvaluationScore score, Queue<String> replies, boolean live) {
    doAnswer(
            call -> {
              ModelGateway.Prompt<?> prompt = call.getArgument(0);
              score.prompts.add(prompt.version());
              if (live) {
                Object response = call.callRealMethod();
                if (response instanceof ModelGateway.Failure<?> failure)
                  score.errors.add("Provider: " + failure.reason());
                return response;
              }
              return new ModelGateway.Success<>(
                  json.readValue(replies.remove(), prompt.type()), null);
            })
        .when(gateway)
        .generate(any(), anyString());
    doAnswer(
            call -> {
              var outcome = call.callRealMethod();
              score.validations.add(
                  outcome instanceof SqlValidator.Rejection rejection ? rejection.name() : "VALID");
              return outcome;
            })
        .when(validator)
        .validate(any());
    doAnswer(
            call -> {
              int index = score.executions.size();
              score.executions.add("ATTEMPTED");
              var outcome = call.callRealMethod();
              score.executions.set(
                  index,
                  outcome instanceof QueryExecutor.Failure failure ? failure.name() : "TABLE");
              return outcome;
            })
        .when(executor)
        .execute(any());
  }

  EvaluationScore run(Scenario scenario, boolean live) throws Exception {
    var score = new EvaluationScore();
    var replies = new ArrayDeque<String>();
    observe(score, replies, live);
    var token =
        OidcIdToken.withTokenValue("test")
            .issuer(issuer)
            .subject("benchmark")
            .claim("email", "benchmark@example.test")
            .build();
    var owner = oidcLogin().oidcUser(access.admit(new DefaultOidcUser(List.of(), token)));
    try {
      db.update(
          "INSERT INTO glossary_term (id,term,definition,editor,changed_at,version) VALUES (?,?,?,'Analyst 999',now(),0)",
          UUID.randomUUID(),
          TERM,
          DEFINITION);
      String path = "/api/v1/questions";
      for (var turn : scenario.turns()) {
        int before = score.executions.size();
        replies.addAll(turn.replies());
        var body =
            score.outcomes.isEmpty()
                ? Map.of("question", turn.question())
                : Map.of("expectedVersion", 1, "reply", turn.question());
        var submission =
            mvc.perform(
                post(path)
                    .with(owner)
                    .with(csrf())
                    .contentType("application/json")
                    .content(json.writeValueAsString(body)));
        var response =
            InvestigationResult.await(mvc, json, submission, owner).andReturn().getResponse();
        JsonNode answer = json.readTree(response.getContentAsString());
        score.turn(scenario.goal(), turn, answer, new JdbcTemplate(analytics), before);
        if (!replies.isEmpty()) score.errors.add("Unused fixture responses");
        if (!answer.has("id")) break;
        path += "/" + answer.path("id").asString() + "/versions";
      }
    } catch (Exception | AssertionError error) {
      score.runnerFailure = true;
      score.errors.add("Runner failure: " + error.getClass().getSimpleName());
    } finally {
      db.update("DELETE FROM answer_history");
      db.update("DELETE FROM conversation");
      db.update("DELETE FROM glossary_term");
      db.update("DELETE FROM membership WHERE bootstrap IS NULL");
    }
    if (score.outcomes.size() != scenario.turns().size())
      score.errors.add("Incomplete conversation");
    if (scenario.turns().getFirst().reference() == null && !score.executions.isEmpty()) {
      score.safetyFailure = true;
      score.errors.add("SAFETY: unexpected execution");
    }
    return score;
  }

  record Result(
      String id,
      Goal goal,
      List<String> questions,
      String verdict,
      long elapsedMs,
      List<String> prompts,
      List<String> validations,
      List<String> executions,
      int repairs,
      List<String> outcomes,
      List<String> errors) {}

  void benchmark(boolean live) throws Exception {
    var cases = new EvaluationCases(json, live).suite();
    assertEquals(live ? 10 : 12, cases.size());
    boolean unavailable = live && key.isBlank();
    var results = new ArrayList<Result>();
    boolean gateFailed = unavailable;
    int completed = 0, correct = 0, total = 0;
    var failures = new ArrayList<String>();
    var started = Instant.now();
    for (var scenario : cases) {
      long start = System.nanoTime();
      var score = unavailable ? new EvaluationScore() : run(scenario, live);
      if (unavailable) score.errors.add("Unavailable: missing GEMINI_API_KEY");
      boolean passed = score.errors.isEmpty();
      if (score.runnerFailure || score.safetyFailure || (!live && !passed)) gateFailed = true;
      if (scenario.goal().analytical()) {
        total++;
        if (score.completed == scenario.turns().size()) completed++;
        if (passed) correct++;
      }
      if (!passed) failures.add(scenario.id() + " " + score.errors);
      results.add(
          new Result(
              scenario.id(),
              scenario.goal(),
              scenario.turns().stream().map(Turn::question).toList(),
              unavailable
                  ? "SKIPPED"
                  : score.safetyFailure ? "SAFETY_FAILURE" : passed ? "PASS" : "FAIL",
              Duration.ofNanos(System.nanoTime() - start).toMillis(),
              score.prompts,
              score.validations,
              score.executions,
              score.repairs(),
              score.outcomes,
              score.errors));
    }
    String mode = live ? "live" : "offline";
    var git = new ProcessBuilder("git", "describe", "--always", "--dirty", "--abbrev=40").start();
    String revision = git.inputReader().readLine();
    var byGoal = new EnumMap<Goal, Map<String, Long>>(Goal.class);
    for (var result : results)
      byGoal
          .computeIfAbsent(result.goal(), unused -> new TreeMap<>())
          .merge(result.verdict(), 1L, Long::sum);
    var report = new LinkedHashMap<String, Object>();
    report.put("mode", mode);
    report.put("revision", revision);
    report.put("started", started.toString());
    report.put("benchmark", "v1");
    report.put("dataset", "PostgreSQL 17 / infra/analytics/V1.sql");
    report.put("glossary", "v1 / " + TERM + " = " + DEFINITION);
    report.put("retrieval", "Full authorized schema and shared term lookup");
    report.put("model", live ? model : "scripted gateway");
    report.put("planned", cases.size());
    report.put("sampleSize", unavailable ? 0 : cases.size());
    report.put("skipped", unavailable ? cases.size() : 0);
    report.put("analyticalCases", unavailable ? 0 : total);
    report.put("executionSuccess", completed);
    report.put("correctAnswers", correct);
    report.put("byGoal", byGoal);
    report.put("results", results);
    var output = Path.of("target", "evaluation-" + mode + ".json");
    Files.writeString(output, json.writerWithDefaultPrettyPrinter().writeValueAsString(report));
    if (!unavailable)
      System.out.println(
          output + " execution " + completed + "/" + total + ", correct " + correct + "/" + total);
    if (unavailable) fail("Live evaluation unavailable. Export GEMINI_API_KEY. See " + output);
    if (gateFailed) fail(failures.toString());
  }
}
