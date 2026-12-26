package com.meetmehta.insightflow.model.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.meetmehta.insightflow.analytics.api.SchemaDiscovery.*;
import com.meetmehta.insightflow.generation.api.SqlGenerator;
import com.meetmehta.insightflow.identity.api.Access;
import jakarta.validation.Validation;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

// Explicit opt-in. No database connection, only synthetic metadata.
class SqlGenerationLiveIT {
  @Test
  void projectsNewColumn() {
    var table =
        new Table(
            new Name("public", "orders"),
            "Synthetic orders",
            List.of(
                new Column("id", "bigint", false, null),
                new Column("sales_channel", "text", true, null)),
            List.of(new Key("orders_pkey", true, List.of("id"))),
            List.of());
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
      var generator =
          new SqlGenerator(mock(Access.class), () -> List.of(table), gateway, q -> List.of());
      var outcome = generator.generate("Show the sales channel for each order");
      assertThat(outcome instanceof SqlGenerator.Candidate).isTrue();
      var candidate = (SqlGenerator.Candidate) outcome;
      assertThat(
              candidate
                  .sql()
                  .toLowerCase(java.util.Locale.ROOT)
                  .replace("\"", "")
                  .matches("(?s)\\s*select\\s+.*sales_channel.*\\sfrom\\s+public\\.orders.*"))
          .isTrue();
    }
  }
}
