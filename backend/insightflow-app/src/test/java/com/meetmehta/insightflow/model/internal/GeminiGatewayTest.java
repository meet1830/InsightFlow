package com.meetmehta.insightflow.model.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.genai.types.HttpOptions;
import com.meetmehta.insightflow.model.api.ModelGateway.*;
import com.sun.net.httpserver.HttpServer;
import jakarta.validation.Validation;
import jakarta.validation.constraints.NotBlank;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(OutputCaptureExtension.class)
class GeminiGatewayTest {
  record Label(@NotBlank String label) {}

  static final Prompt<Label> LABEL =
      new Prompt<>("label-v1", "Assign a short category label to this product.", Label.class);
  private final AtomicInteger calls = new AtomicInteger();
  private HttpServer server;
  private GeminiGateway gateway;
  private volatile int status = 200;
  private volatile boolean delayed;
  private volatile String body;
  private volatile String request;
  private final java.util.concurrent.ExecutorService workers =
      Executors.newVirtualThreadPerTaskExecutor();
  private final jakarta.validation.ValidatorFactory factory =
      Validation.buildDefaultValidatorFactory();

  @BeforeEach
  void start() throws Exception {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.setExecutor(workers);
    server.createContext(
        "/",
        exchange -> {
          try (exchange) {
            calls.incrementAndGet();
            request =
                exchange.getRequestURI().getPath()
                    + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (delayed) {
              try {
                Thread.sleep(2500);
              } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
              }
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
          }
        });
    server.start();
    gateway = create(true, "sentinel-key");
    reply("{\"label\":\"books\"}", true);
  }

  private GeminiGateway create(boolean enabled, String key) {
    return new GeminiGateway(
        new ModelSettings(
            enabled, "gemini-3.5-flash-lite", "gemini-embedding-2", Duration.ofSeconds(1)),
        factory.getValidator(),
        key,
        HttpOptions.builder().baseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/"));
  }

  @AfterEach
  void stop() {
    gateway.close();
    server.stop(0);
    workers.shutdownNow();
    factory.close();
  }

  private void reply(String content, boolean usage) {
    body =
        """
    {"candidates":[{"content":{"role":"model","parts":[{"text":%s}]},"finishReason":"STOP","index":0}]%s}
    """
            .formatted(
                new JsonMapper().writeValueAsString(content),
                usage
                    ? ",\"usageMetadata\":{\"promptTokenCount\":12,\"candidatesTokenCount\":0,\"totalTokenCount\":12}"
                    : "");
  }

  @Test
  void decodesAndRecordsUsageWithoutContent(CapturedOutput logs) {
    var result = gateway.generate(LABEL, "sentinel-input");
    assertThat(result).isInstanceOf(Success.class);
    assertThat(((Success<Label>) result).value()).isEqualTo(new Label("books"));
    assertThat(request)
        .contains("gemini-3.5-flash-lite", "sentinel-input", "Assign a short", "label");
    assertThat(result.metadata().inputTokens()).isEqualTo(12);
    assertThat(result.metadata().outputTokens()).isZero();
    assertThat(logs.getAll()).contains("label-v1", "SUCCESS").doesNotContain("sentinel", "books");
  }

  @Test
  void absentUsageStaysUnknown() {
    reply("{\"label\":\"books\"}", false);
    var result = gateway.generate(LABEL, "book");
    assertThat(result).isInstanceOf(Success.class);
    assertThat(result.metadata().inputTokens()).isNull();
    assertThat(result.metadata().outputTokens()).isNull();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "sentinel-output",
        "{\"label\":42}",
        "{}",
        "{\"label\":\" \"}",
        "null",
        "{\"label\":\"x\"} {}"
      })
  void rejectsInvalidOutput(String text, CapturedOutput logs) {
    reply(text, true);
    fails(Reason.INVALID_OUTPUT);
    assertThat(logs.getAll()).doesNotContain("sentinel");
  }

  private void fails(Reason reason) {
    var result = gateway.generate(LABEL, "sentinel-input");
    assertThat(result).isEqualTo(new Failure<>(reason, result.metadata()));
    assertThat(result.metadata().elapsed()).isPositive();
    assertThat(calls.get()).isOne();
  }

  @ParameterizedTest
  @ValueSource(ints = {429, 503})
  void classifiesProviderFailureOnce(int code, CapturedOutput logs) {
    status = code;
    body = "{\"error\":{\"code\":" + code + ",\"message\":\"sentinel-provider\"}}";
    fails(code == 429 ? Reason.RATE_LIMITED : Reason.UNAVAILABLE);
    assertThat(logs.getAll()).doesNotContain("sentinel");
  }

  @Test
  void timeoutAllowsNextCall() {
    delayed = true;
    fails(Reason.TIMEOUT);
    delayed = false;
    assertThat(gateway.generate(LABEL, "book")).isInstanceOf(Success.class);
    assertThat(calls.get()).isEqualTo(2);
  }

  @Test
  void disabledOrMissingKeyMakesNoRequest() {
    try (var disabled = create(false, "sentinel-key");
        var missing = create(true, "")) {
      for (var service : java.util.List.of(disabled, missing)) {
        var result = service.generate(LABEL, "book");
        assertThat(result).isEqualTo(new Failure<>(Reason.UNAVAILABLE, result.metadata()));
      }
    }
    assertThat(calls.get()).isZero();
  }
}
