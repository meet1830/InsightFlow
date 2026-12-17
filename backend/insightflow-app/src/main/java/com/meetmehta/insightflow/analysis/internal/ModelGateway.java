package com.meetmehta.insightflow.analysis.internal;

interface ModelGateway {
  // Only application code chooses the resource and response type.
  record Prompt<T>(String version, Class<T> responseType) {
    public Prompt {
      if (!version.matches("[a-z0-9-]+-v[0-9]+"))
        throw new IllegalArgumentException("Invalid prompt version");
    }
  }

  <T> T generate(Prompt<T> prompt, String input);

  interface Correctable {
    boolean canCorrectFormat();
  }

  enum Failure {
    JSON_FENCE,
    DISABLED,
    AUTHENTICATION,
    MODEL_UNAVAILABLE,
    RATE_LIMIT,
    TIMEOUT,
    PROVIDER,
    REFUSED,
    INVALID_RESPONSE
  }

  final class ModelException extends RuntimeException {
    private final Failure failure;

    ModelException(Failure failure) {
      super(failure.name());
      this.failure = failure;
    }

    Failure failure() {
      return failure;
    }
  }
}
