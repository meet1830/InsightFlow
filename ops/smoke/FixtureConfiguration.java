package com.meetmehta.insightflow.analysis.internal;

import static com.meetmehta.insightflow.analysis.internal.PlanDraft.*;

import org.springframework.context.annotation.*;
import tools.jackson.databind.json.JsonMapper;

// Copied into the disposable smoke build only. No provider credentials.
@Configuration
class FixtureConfiguration {
  @Bean
  @Primary
  ModelGateway fixtureGateway(JsonMapper json) {
    return new ModelGateway() {
      @Override
      public <T> T generate(Prompt<T> prompt, String input) {
        try {
          Thread.sleep(1500);
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          throw new IllegalStateException();
        }
        var question = json.readTree(input).get("question").asString();
        var draft = switch (question) {
          case "What was monthly net revenue in Maharashtra for the last six completed months?" ->
              new PlanDraft(Action.TREND, State.MAHARASHTRA, "6M", "", View.AUTO);
          case "Which five categories had the highest return rate in Maharashtra for the last six completed months?" ->
              new PlanDraft(Action.RANKING, State.MAHARASHTRA, "6M", "5", View.AUTO);
          case "How do late refunds affect net revenue?" ->
              new PlanDraft(Action.DEFINE_NET_REVENUE, State.ALL_AUTHORIZED, "", "", View.AUTO);
          case "Compare that with the same period last year." ->
              new PlanDraft(Action.COMPARE, State.INHERIT, "", "", View.AUTO);
          case "Karnataka instead" ->
              new PlanDraft(Action.REFINE, State.KARNATAKA, "", "", View.AUTO);
          case "Top five categories by return rate" ->
              new PlanDraft(Action.RANKING, State.ALL_AUTHORIZED, "", "5", View.AUTO);
          case "June 2026" ->
              new PlanDraft(Action.ANSWER, State.INHERIT, "2026-06-01/2026-06-30", "", View.AUTO);
          default -> new PlanDraft(Action.UNSUPPORTED, State.ALL_AUTHORIZED, "", "", View.AUTO);
        };
        return prompt.responseType().cast(draft);
      }
    };
  }
}
