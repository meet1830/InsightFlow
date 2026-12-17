package com.meetmehta.insightflow.analysis.internal;

import static com.meetmehta.insightflow.analysis.internal.SpringAiModelGatewayTest.*;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class GeminiLiveIT {
  @Test
  void extractsRegionFromSyntheticQuestion() {
    new ApplicationContextRunner()
        .withUserConfiguration(GeminiConfiguration.class)
        .withPropertyValues("ai.enabled=true")
        .run(
            context -> {
              var result =
                  context.getBean(ModelGateway.class).generate(PROMPT, "Show sales in Maharashtra");
              assertThat("Maharashtra".equals(result.region())).isTrue();
            });
  }
}
