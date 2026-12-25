package com.meetmehta.insightflow.identity.internal;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "model.enabled=true")
class AiEvaluationLiveIT extends EvaluationRunner {
  @Test
  void measureHoldout() throws Exception {
    benchmark(true);
  }
}
