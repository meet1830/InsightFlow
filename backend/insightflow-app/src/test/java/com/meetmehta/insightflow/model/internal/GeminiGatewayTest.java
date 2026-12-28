package com.meetmehta.insightflow.model.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.meetmehta.insightflow.model.api.ModelGateway.*;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class GeminiGatewayTest extends GeminiFixture {
  record Label(@NotBlank String label) {}

  static final Prompt<Label> LABEL =
      new Prompt<>("label-v1", "Assign a short category label to this product.", Label.class);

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
  void exhaustedBudgetPreventsRetryFromReachingProvider() {
    transientFailures = 1;
    permit = () -> calls.get() == 0;
    fails(Reason.RATE_LIMITED);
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
    assertThat(
            metrics.get("insightflow.model.duration").tag("outcome", reason.name()).timer().count())
        .isOne();
    assertThat(metrics.getMeters())
        .allSatisfy(m -> assertThat(m.getId().toString()).doesNotContain("sentinel"));
  }

  @ParameterizedTest
  @ValueSource(ints = {429, 400})
  void classifiesProviderFailureOnce(int code, CapturedOutput logs) {
    status = code;
    body = "{\"error\":{\"code\":" + code + ",\"message\":\"sentinel-provider\"}}";
    fails(code == 429 ? Reason.RATE_LIMITED : Reason.UNAVAILABLE);
    assertThat(logs.getAll()).doesNotContain("sentinel");
  }

  @Test
  void recoversFromServiceUnavailable() {
    transientFailures = 2;
    assertThat(gateway.generate(LABEL, "book")).isInstanceOf(Success.class);
    assertThat(calls.get()).isEqualTo(3);
    assertThat(metrics.get("insightflow.model.calls").counter().count()).isEqualTo(3);
    assertThat(metrics.get("insightflow.model.duration").tag("outcome", "SUCCESS").timer().count())
        .isOne();
    assertThat(metrics.get("insightflow.model.tokens").tag("direction", "input").counter().count())
        .isEqualTo(12);
  }

  @Test
  void stopsAfterFourRetries(CapturedOutput logs) {
    status = 502;
    body = "sentinel-provider";
    try (var service = create(true, "sentinel-key", 15)) {
      var result = service.generate(LABEL, "book");
      assertThat(result).isEqualTo(new Failure<>(Reason.UNAVAILABLE, result.metadata()));
      assertThat(result.metadata().elapsed())
          .isGreaterThanOrEqualTo(java.time.Duration.ofMillis(7500));
      assertThat(calls.get()).isEqualTo(5);
      assertThat(logs.getAll()).doesNotContain("sentinel");
    }
  }

  @Test
  void cancellationDuringBackoffPreventsAnotherRequest() throws Exception {
    transientFailures = 5;
    var token = new com.meetmehta.insightflow.work.api.Cancellation();
    var worker = Thread.startVirtualThread(() -> token.run(() -> gateway.generate(LABEL, "book")));
    org.awaitility.Awaitility.await()
        .atMost(java.time.Duration.ofSeconds(2))
        .until(() -> calls.get() == 2);
    token.cancel();
    assertThat(worker.join(java.time.Duration.ofMillis(750))).isTrue();
    assertThat(calls.get()).isEqualTo(2);
  }

  @Test
  void backoffSharesTheCallDeadline() {
    transientFailures = 5;
    var result = gateway.generate(LABEL, "book");
    assertThat(result).isEqualTo(new Failure<>(Reason.TIMEOUT, result.metadata()));
    assertThat(calls.get()).isBetween(1, 3);
  }

  @Test
  void cancellationAbortsOnlyThePendingTransport() throws Exception {
    streamWhitespace = true;
    var token = new com.meetmehta.insightflow.work.api.Cancellation();
    var result = new java.util.concurrent.CompletableFuture<Result<Label>>();
    var worker =
        Thread.startVirtualThread(
            () -> token.run(() -> result.complete(gateway.generate(LABEL, "book"))));
    org.awaitility.Awaitility.await()
        .atMost(java.time.Duration.ofSeconds(2))
        .until(() -> calls.get() == 1);
    token.cancel();
    assertThat(result.get(1500, java.util.concurrent.TimeUnit.MILLISECONDS))
        .isInstanceOf(Failure.class);
    worker.join();
    assertThat(disconnected.await(1, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
    streamWhitespace = false;
    assertThat(gateway.generate(LABEL, "book")).isInstanceOf(Success.class);
    assertThat(calls.get()).isEqualTo(2);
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
