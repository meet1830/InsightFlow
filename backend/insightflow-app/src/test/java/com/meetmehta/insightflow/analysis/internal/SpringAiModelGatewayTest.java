package com.meetmehta.insightflow.analysis.internal;

import static com.meetmehta.insightflow.analysis.internal.ModelGateway.*;
import static org.assertj.core.api.Assertions.*;

import com.google.genai.types.HttpOptions;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(OutputCaptureExtension.class)
class SpringAiModelGatewayTest {
  static final String MODEL = "gemini-3.5-flash-lite";

  record Region(String region) {}

  static final Prompt<Region> PROMPT = new Prompt<>("region-v1", Region.class);
  final AtomicInteger calls = new AtomicInteger();
  final AtomicReference<String> request = new AtomicReference<>();
  static final String VALID = "{\"region\":\"Maharashtra\"}";

  private Region call(int status, String body, int timeout) throws Exception {
    return withServer(
        status,
        i -> body,
        timeout,
        gateway -> gateway.generate(PROMPT, "private-question {literal}"));
  }

  private <T> T withServer(
      int status,
      java.util.function.IntFunction<String> replies,
      int timeout,
      java.util.function.Function<ModelGateway, T> execute)
      throws Exception {
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/",
        exchange -> {
          try (exchange) {
            String body = replies.apply(calls.incrementAndGet());
            request.set(
                exchange.getRequestURI().getPath()
                    + new String(exchange.getRequestBody().readAllBytes()));
            if (status == 0) {
              try {
                Thread.sleep(1500);
              } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
              }
              return;
            }
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, 0);
            exchange.getResponseBody().write(body.getBytes());
          }
        });
    server.start();
    try (var client =
        GeminiConfiguration.client(
            "fixture-key",
            HttpOptions.builder()
                .baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
                .timeout(timeout))) {
      return execute.apply(new SpringAiModelGateway(client, MODEL));
    } finally {
      server.stop(0);
    }
  }

  private static final String TREND =
      """
    {"action":"TREND","period":"6M","size":"","state":"MAHARASHTRA","view":"AUTO"}
    """;

  private com.meetmehta.insightflow.analysis.api.QueryPlanner.Result plan(
      String first, String second) throws Exception {
    var schemas = new FullSchemaContextProvider(StructuredQueryPlannerTest::snapshot);
    return withServer(
        200,
        i -> response(i == 1 ? first : second, "STOP", false),
        5000,
        gateway ->
            new StructuredQueryPlanner(
                    schemas,
                    gateway,
                    new JsonMapper(),
                    q -> com.meetmehta.insightflow.analytics.api.MetricDefinition.CURRENT)
                .plan("private-question"));
  }

  @Test
  void correctsOnlyFencedJsonWithoutReplayingIt(CapturedOutput logs) throws Exception {
    var result = plan("```json\n" + TREND + "```", TREND);
    assertThat(result)
        .isInstanceOf(com.meetmehta.insightflow.analysis.api.QueryPlanner.Candidate.class);
    assertThat(calls.get()).isEqualTo(2);
    assertThat(request.get())
        .contains(
            "JSON_ONLY",
            "TREND means monthly NET_REVENUE",
            "use DEFINE_NET_REVENUE or DEFINE_UNIT_RETURN_RATE",
            "original order month",
            "shipping_region_id",
            "regions.id",
            "private-question",
            "responseJsonSchema",
            "2026-12-01")
        .doesNotContain("```json", "private metadata");
    assertThat(logs.getAll())
        .contains("JSON_FENCE", "plan-v4")
        .doesNotContain("private-question", "MAHARASHTRA");
  }

  @Test
  void rejectsUntrustedReplacementAndUnexpectedFields() throws Exception {
    var sql = TREND.replace("}", ",\"sql\":\"private SQL\"}");
    assertThat(plan("```json\n" + TREND + "```", sql))
        .isEqualTo(com.meetmehta.insightflow.analysis.api.QueryPlanner.Stopped.INVALID_RESPONSE);
    assertThat(calls.get()).isEqualTo(2);
    for (String bad :
        new String[] {
          sql,
          "```json\n" + sql + "```",
          "```json\n" + TREND.replace("TREND", "DENIED") + "```",
          TREND.replace("\"TREND\"", "0")
        }) {
      calls.set(0);
      assertThat(plan(bad, TREND))
          .isEqualTo(com.meetmehta.insightflow.analysis.api.QueryPlanner.Stopped.INVALID_RESPONSE);
      assertThat(calls.get()).isOne();
    }
  }

  private String response(String content, String reason, boolean usage) {
    return """
      {"candidates":[{"content":{"role":"model","parts":[{"text":%s}]},"finishReason":"%s"}]%s}
      """
        .formatted(
            new JsonMapper().writeValueAsString(content),
            reason,
            usage
                ? ",\"usageMetadata\":{\"promptTokenCount\":11,\"candidatesTokenCount\":7,\"totalTokenCount\":18}"
                : "");
  }

  @Test
  void sendsSchemaAndSeparateMessagesAndCapturesUsage(CapturedOutput logs) throws Exception {
    assertThat(call(200, response(VALID, "STOP", true), 5000)).isEqualTo(new Region("Maharashtra"));
    assertThat(request.get())
        .contains(
            MODEL,
            "Extract the Indian state",
            "private-question {literal}",
            "responseJsonSchema",
            "region",
            "application/json");
    assertThat(calls.get()).isOne();
    assertThat(logs.getAll())
        .contains(
            "durationMs",
            "SUCCESS",
            "region-v1",
            "inputTokens=\"11\"",
            "outputTokens=\"7\"",
            "totalTokens=\"18\"")
        .doesNotContain("fixture-key", "private-question", "Maharashtra");
  }

  @Test
  void handlesAbsentUsage(CapturedOutput logs) throws Exception {
    assertThat(call(200, response(VALID, "STOP", false), 5000))
        .isEqualTo(new Region("Maharashtra"));
    assertThat(logs.getAll()).doesNotContain("totalTokens", "inputTokens", "outputTokens");
  }

  @ParameterizedTest
  @CsvSource({
    "401,AUTHENTICATION",
    "403,AUTHENTICATION",
    "404,MODEL_UNAVAILABLE",
    "429,RATE_LIMIT",
    "503,PROVIDER",
    "0,TIMEOUT"
  })
  void classifiesSingleAttempt(int status, Failure expected, CapturedOutput logs) {
    assertThatThrownBy(
            () ->
                call(
                    status,
                    "{\"error\":{\"code\":" + status + ",\"message\":\"private-error\"}}",
                    status == 0 ? 500 : 5000))
        .isInstanceOf(ModelException.class)
        .hasMessage(expected.name())
        .hasNoCause();
    assertThat(calls.get()).isOne();
    assertThat(logs.getAll())
        .contains("durationMs", expected.name())
        .doesNotContain("fixture-key", "private-question", "private-error");
  }

  @Test
  void rejectsUntrustedResponses(CapturedOutput logs) {
    for (String bad :
        new String[] {
          "private-answer",
          "{}",
          "null",
          "{\"region\":null}",
          "{\"region\":\"x\",\"execute\":true}",
          "{\"region\":123}",
          "{\"region\":\"x\",\"region\":\"y\"}",
          VALID + VALID
        }) {
      assertThatThrownBy(() -> call(200, response(bad, "STOP", false), 5000))
          .hasMessage("INVALID_RESPONSE");
    }
    assertThatThrownBy(() -> call(200, response(VALID, "SAFETY", true), 5000))
        .hasMessage("REFUSED");
    assertThat(logs.getAll()).doesNotContain("private-answer", "Maharashtra");
  }

  @Test
  void staysDisabledEvenWithAKey() {
    new ApplicationContextRunner()
        .withUserConfiguration(GeminiConfiguration.class)
        .withPropertyValues("GEMINI_API_KEY=fixture-key")
        .run(
            context -> {
              assertThat(context).doesNotHaveBean(com.google.genai.Client.class);
              assertThatThrownBy(() -> context.getBean(ModelGateway.class).generate(PROMPT, "test"))
                  .hasMessage("DISABLED");
            });
  }

  @Test
  void enablingWithoutAKeyFailsAtStartup() {
    new ApplicationContextRunner()
        .withUserConfiguration(GeminiConfiguration.class)
        .withPropertyValues("ai.enabled=true", "GEMINI_API_KEY=")
        .run(
            context ->
                assertThat(context.getStartupFailure())
                    .hasRootCauseMessage("GEMINI_API_KEY is required when AI is enabled"));
  }
}
