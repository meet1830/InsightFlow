package com.meetmehta.insightflow.model.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.meetmehta.insightflow.model.api.ModelGateway.Success;
import jakarta.validation.Validation;
import java.time.Duration;
import org.junit.jupiter.api.Test;

// Explicit -Dtest=GeminiLiveIT only. Never use business data here.
class GeminiLiveIT {
  @Test
  void labelsSyntheticProduct() {
    var settings =
        new ModelSettings(
            true, "gemini-3.5-flash-lite", "gemini-embedding-2", Duration.ofSeconds(15));
    try (var factory = Validation.buildDefaultValidatorFactory();
        var gateway =
            new GeminiGateway(
                settings,
                factory.getValidator(),
                System.getenv().getOrDefault("GEMINI_API_KEY", ""),
                com.google.genai.types.HttpOptions.builder(),
                new io.micrometer.core.instrument.simple.SimpleMeterRegistry())) {
      var result = gateway.generate(GeminiGatewayTest.LABEL, "A cotton T-shirt");
      assertThat(result).isInstanceOf(Success.class);
    }
  }
}
