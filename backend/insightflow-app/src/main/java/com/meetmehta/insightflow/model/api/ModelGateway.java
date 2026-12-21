package com.meetmehta.insightflow.model.api;

import java.time.Duration;

public interface ModelGateway {
  // Version and instructions belong to the application. Keep untrusted input separate.
  record Prompt<T extends Record>(String version, String instructions, Class<T> type) {}

  <T extends Record> Result<T> generate(Prompt<T> prompt, String input);

  sealed interface Result<T> {
    Metadata metadata();
  }

  record Success<T>(T value, Metadata metadata) implements Result<T> {}

  record Failure<T>(Reason reason, Metadata metadata) implements Result<T> {}

  enum Reason {
    UNAVAILABLE,
    RATE_LIMITED,
    TIMEOUT,
    INVALID_OUTPUT
  }

  // Null token counts mean the provider did not report usage.
  record Metadata(
      String version, String model, Duration elapsed, Integer inputTokens, Integer outputTokens) {}
}
