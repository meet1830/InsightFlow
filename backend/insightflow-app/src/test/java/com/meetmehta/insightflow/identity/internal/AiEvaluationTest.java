package com.meetmehta.insightflow.identity.internal;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "model.enabled=false")
class AiEvaluationTest extends EvaluationRunner {
  @Test
  void fixturesMeetEveryContract() throws Exception {
    benchmark(false);
  }

  @Test
  void executableJoinCanCountAnOrderTwice() throws Exception {
    var score = run(new EvaluationCases(json, false).doubleCount(), false);
    assertThat(score.completed).isOne();
    assertThat(score.errors).singleElement().asString().contains("expected 25000, received 47871");
  }
}
