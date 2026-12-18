package com.meetmehta.insightflow.analysis.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.meetmehta.insightflow.analysis.api.QueryPlanner;
import com.meetmehta.insightflow.analytics.api.QueryPlan;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.databind.json.JsonMapper;

class PlanningLiveIT {
  @Test
  void plansSyntheticTrend() {
    new ApplicationContextRunner()
        .withUserConfiguration(GeminiConfiguration.class)
        .withPropertyValues("ai.enabled=true")
        .run(
            context -> {
              var planner =
                  new StructuredQueryPlanner(
                      new FullSchemaContextProvider(StructuredQueryPlannerTest::snapshot),
                      context.getBean(ModelGateway.class),
                      new JsonMapper(),
                      q -> com.meetmehta.insightflow.analytics.api.MetricDefinition.CURRENT);
              var result =
                  planner.plan(
                      "What was monthly net revenue in Maharashtra for the last six completed months?");
              assertThat(result).isInstanceOf(QueryPlanner.Candidate.class);
              var plan = ((QueryPlanner.Candidate) result).plan();
              assertThat(plan.metric()).isEqualTo(QueryPlan.Metric.NET_REVENUE);
              assertThat(plan.shippingState()).isEqualTo(QueryPlan.ShippingState.MAHARASHTRA);
              assertThat(plan.startInclusive()).isEqualTo("2026-06-01");
              assertThat(plan.endExclusive()).isEqualTo("2026-12-01");
            });
  }
}
