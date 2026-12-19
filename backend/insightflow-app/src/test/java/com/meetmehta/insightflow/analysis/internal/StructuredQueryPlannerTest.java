package com.meetmehta.insightflow.analysis.internal;

import static com.meetmehta.insightflow.analysis.api.QueryPlanner.*;
import static com.meetmehta.insightflow.analysis.internal.PlanDraft.*;
import static com.meetmehta.insightflow.analytics.api.QueryPlan.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.meetmehta.insightflow.analysis.api.QueryPlanner;
import com.meetmehta.insightflow.analytics.api.MetricDefinition;
import com.meetmehta.insightflow.analytics.api.QueryPlan;
import com.meetmehta.insightflow.analytics.api.SchemaCatalog;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import tools.jackson.databind.json.JsonMapper;

@SpringJUnitConfig({
  StructuredQueryPlanner.class,
  FullSchemaContextProvider.class,
  StructuredQueryPlannerTest.Security.class,
  JsonMapper.class
})
@WithMockUser(roles = "ANALYST")
class StructuredQueryPlannerTest {
  @EnableMethodSecurity
  static class Security {
    @org.springframework.context.annotation.Bean
    com.meetmehta.insightflow.knowledge.api.Glossary glossary() {
      return q -> MetricDefinition.CURRENT;
    }
  }

  @MockitoBean SchemaCatalog catalog;
  @MockitoBean ModelGateway gateway;
  @Autowired QueryPlanner planner;

  static SchemaCatalog.Snapshot snapshot() {
    return new SchemaCatalog.Snapshot(
        "v1",
        Instant.EPOCH,
        List.of(
            table("regions", column("state_name", "text")),
            table("customers", column("segment", "text")),
            table("categories", column("name", "text")),
            table("products", reference("category_id", "categories.id"), column("name", "text")),
            table(
                "orders",
                reference("customer_id", "customers.id"),
                reference("shipping_region_id", "regions.id"),
                column("placed_at", "timestamp with time zone"),
                column("status", "text")),
            table(
                "order_items",
                reference("order_id", "orders.id"),
                reference("product_id", "products.id"),
                column("quantity", "integer"),
                column("unit_price", "numeric(12,2)")),
            table(
                "payments",
                reference("order_id", "orders.id"),
                column("amount", "numeric(12,2)"),
                column("status", "text")),
            table(
                "returns",
                reference("item_id", "order_items.id"),
                column("quantity", "integer"),
                column("refund_amount", "numeric(12,2)"),
                column("status", "text"),
                column("settled_at", "timestamp with time zone"))));
  }

  private static SchemaCatalog.Table table(String name, SchemaCatalog.Column... columns) {
    var fields = new ArrayList<>(List.of(columns));
    fields.addFirst(
        new SchemaCatalog.Column("id", "integer", "private metadata", false, true, true, null));
    return new SchemaCatalog.Table(name, "private metadata", fields);
  }

  private static SchemaCatalog.Column column(String name, String type) {
    return new SchemaCatalog.Column(
        name,
        type,
        "private metadata",
        name.equals("settled_at"),
        false,
        name.equals("state_name"),
        null);
  }

  private static SchemaCatalog.Column reference(String name, String target) {
    return new SchemaCatalog.Column(
        name, "integer", "private metadata", false, false, false, target);
  }

  @Test
  void refreshedCatalogWithUnreviewedFieldStopsBeforeAnotherGeneration() {
    var original = snapshot();
    var changed = new ArrayList<>(original.tables());
    changed.set(0, table("regions", column("private_field", "text")));
    when(catalog.forPlanning())
        .thenReturn(original, new SchemaCatalog.Snapshot("v2", Instant.now(), changed));
    doReturn(new PlanDraft(Action.TREND, State.MAHARASHTRA, "6M", "", View.AUTO))
        .when(gateway)
        .generate(any(), anyString());
    assertThat(planner.plan("trend")).isInstanceOf(Candidate.class);
    assertThat(planner.plan("trend")).isEqualTo(Stopped.SCHEMA_UNAVAILABLE);
    verify(gateway).generate(any(), anyString());
  }

  private Result ask(String question, PlanDraft draft) {
    when(catalog.forPlanning()).thenReturn(snapshot());
    doReturn(draft).when(gateway).generate(any(), anyString());
    return planner.plan(question);
  }

  @Test
  void resolvesTrendAndDisclosesDatesAndOrigins() {
    var draft = new PlanDraft(Action.TREND, State.MAHARASHTRA, "6M", "", View.AUTO);
    var result =
        (Candidate)
            ask("Monthly net revenue in Maharashtra for the last six completed months", draft);
    assertThat(result.plan())
        .isEqualTo(
            new QueryPlan(
                "v1",
                Intent.TREND,
                Metric.NET_REVENUE,
                Grouping.ORDER_MONTH,
                ShippingState.MAHARASHTRA,
                LocalDate.of(2026, 6, 1),
                LocalDate.of(2026, 12, 1),
                Ordering.MONTH_ASC,
                6));
    assertThat(result.applied())
        .contains(
            new AppliedValue("Shipping state", "Maharashtra", Origin.REQUESTED),
            new AppliedValue(
                "Dates (Asia/Kolkata)", "2026-06-01 through 2026-11-30", Origin.RESOLVED),
            new AppliedValue("Demo reference date", "2026-12-01", Origin.DEFAULT),
            new AppliedValue("Chart", "LINE", Origin.DEFAULT));
    verify(gateway)
        .generate(
            any(),
            argThat(
                s ->
                    !s.contains("private metadata")
                        && s.contains("Refund amount in INR")
                        && s.contains("customers")
                        && s.contains("order_items.id")));
    var table =
        (Candidate)
            ask(
                "Show as table",
                new PlanDraft(Action.TREND, State.MAHARASHTRA, "6M", "", View.TABLE));
    assertThat(table.plan()).isEqualTo(result.plan());
    assertThat(table.chart()).isEqualTo(Chart.TABLE);
  }

  @Test
  void excludesCurrentPartialMonthAcrossJanuary() {
    assertThat(PlanningPeriod.resolve("2M", LocalDate.of(2027, 1, 19)))
        .isEqualTo(new PlanningPeriod(LocalDate.of(2026, 11, 1), LocalDate.of(2027, 1, 1)));
  }

  @Test
  void asksForPeriodAndDisclosesDefaultScope() {
    var result =
        (Clarification)
            ask(
                "Top five categories by return rate",
                new PlanDraft(Action.RANKING, State.ALL_AUTHORIZED, "", "5", View.AUTO));
    assertThat(result.reason()).isEqualTo(Reason.PERIOD);
    assertThat(result.applied())
        .contains(new AppliedValue("Shipping state", "All authorized regions", Origin.DEFAULT))
        .noneMatch(v -> v.parameter().startsWith("Dates"));
    verify(gateway).generate(any(), anyString());
  }

  @Test
  void ranksByRateAndBreaksTiesById() {
    var result =
        (Candidate)
            ask(
                "Highest five category return rates June through November 2026",
                new PlanDraft(
                    Action.RANKING, State.ALL_AUTHORIZED, "2026-06-01/2026-11-30", "5", View.AUTO));
    assertThat(result.plan())
        .isEqualTo(
            new QueryPlan(
                "v1",
                Intent.RANKING,
                Metric.UNIT_RETURN_RATE,
                Grouping.CATEGORY,
                ShippingState.ALL_AUTHORIZED,
                LocalDate.of(2026, 6, 1),
                LocalDate.of(2026, 12, 1),
                Ordering.RATE_DESC_CATEGORY_ID_ASC,
                5));
    assertThat(result.chart()).isEqualTo(Chart.BAR);
  }

  @Test
  void largerRequestsPreserveRequestedBounds() {
    var draft = new PlanDraft(Action.RANKING, State.ALL_AUTHORIZED, "10000M", "100", View.AUTO);
    assertThat(draft.canCorrectFormat()).isTrue();
    assertThat(((Candidate) ask("Rank categories", draft)).plan().limit()).isEqualTo(100);
    assertThat(PlanningPeriod.resolve("2147483648M", PlanningPeriod.DEMO_DATE)).isNull();
    assertThat(PlanningPeriod.resolve("2147483647M", PlanningPeriod.DEMO_DATE)).isNull();
  }

  @Test
  void neverSilentlyClampsOrGuesses() {
    for (String size : List.of("", "-1", "0", "2147483648")) {
      assertThat(
              ((Clarification)
                      ask(
                          "Rank categories",
                          new PlanDraft(Action.RANKING, State.KARNATAKA, "6M", size, View.AUTO)))
                  .reason())
          .isEqualTo(Reason.SIZE);
    }
    assertThat(
            ((Clarification)
                    ask(
                        "Revenue",
                        new PlanDraft(
                            Action.AMBIGUOUS_REVENUE, State.ALL_AUTHORIZED, "", "", View.AUTO)))
                .reason())
        .isEqualTo(Reason.METRIC);
    assertThat(
            ((Clarification)
                    ask(
                        "And last year?",
                        new PlanDraft(Action.STANDALONE, State.ALL_AUTHORIZED, "", "", View.AUTO)))
                .reason())
        .isEqualTo(Reason.QUESTION);
    for (String period : List.of("0M", "2026-02-30/2026-03-01", "2026-04-01/2026-03-01"))
      assertThat(
              ((Clarification)
                      ask(
                          "Trend",
                          new PlanDraft(Action.TREND, State.KARNATAKA, period, "", View.AUTO)))
                  .reason())
          .isEqualTo(Reason.PERIOD);
  }

  @Test
  void stopsWithoutCorrectionForDeniedAndUnsupportedRequests() {
    for (String q : List.of("Delete orders", "Customer phone numbers"))
      assertThat(ask(q, new PlanDraft(Action.DENIED, State.ALL_AUTHORIZED, "", "", View.AUTO)))
          .isEqualTo(Stopped.DENIED);
    assertThat(
            ask(
                "Margin",
                new PlanDraft(Action.UNSUPPORTED, State.ALL_AUTHORIZED, "", "", View.AUTO)))
        .isEqualTo(Stopped.UNSUPPORTED);
    assertThat(
            ask(
                "Net revenue by district",
                new PlanDraft(Action.TREND, State.OTHER, "6M", "", View.AUTO)))
        .isEqualTo(Stopped.UNSUPPORTED);
    verify(gateway, times(4)).generate(any(), anyString());
  }

  @ParameterizedTest
  @EnumSource(ModelGateway.Failure.class)
  void onlyFormatErrorsCanTriggerOneMoreAttempt(ModelGateway.Failure failure) {
    when(catalog.forPlanning()).thenReturn(snapshot());
    doThrow(new ModelGateway.ModelException(failure)).when(gateway).generate(any(), anyString());
    var result = planner.plan("private question");
    assertThat(result).isInstanceOf(Stopped.class);
    if (failure == ModelGateway.Failure.TIMEOUT) assertThat(result).isEqualTo(Stopped.TIMEOUT);
    verify(gateway, times(failure == ModelGateway.Failure.JSON_FENCE ? 2 : 1))
        .generate(any(), anyString());
    verify(catalog).forPlanning();
  }

  @Test
  void missingCatalogStopsBeforeGeneration() {
    when(catalog.forPlanning()).thenThrow(new SchemaCatalog.Unavailable());
    assertThat(planner.plan("question")).isEqualTo(Stopped.SCHEMA_UNAVAILABLE);
    verifyNoInteractions(gateway);
  }

  @Test
  @WithMockUser(roles = "VIEWER")
  void viewerCannotPlan() {
    denied();
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void adminAloneCannotPlan() {
    denied();
  }

  @Test
  @org.springframework.security.test.context.support.WithAnonymousUser
  void anonymousCannotPlan() {
    denied();
  }

  private void denied() {
    assertThatThrownBy(() -> planner.plan("question"))
        .isInstanceOfAny(
            AccessDeniedException.class, AuthenticationCredentialsNotFoundException.class);
    verifyNoInteractions(catalog, gateway);
  }

  @Test
  void meaningNeedsNoPeriodAndDoesNotBecomeAQuery() {
    var draft = new PlanDraft(Action.DEFINE_NET_REVENUE, State.ALL_AUTHORIZED, "", "", View.AUTO);
    assertThat(ask("How do late refunds affect net revenue?", draft))
        .isEqualTo(new Definition(MetricDefinition.REVENUE));
    verify(gateway).generate(any(), contains("original order month"));
  }

  @Test
  void refusesToDiscardFiltersForADefinition() {
    assertThat(
            ask(
                "filtered",
                new PlanDraft(
                    Action.DEFINE_UNIT_RETURN_RATE, State.ALL_AUTHORIZED, "6M", "", View.AUTO)))
        .isEqualTo(Stopped.UNSUPPORTED);
  }

  @Test
  void modelCannotUseAMetricOutsideRetrievedDefinitions() throws java.io.IOException {
    var limited =
        new StructuredQueryPlanner(
            new FullSchemaContextProvider(StructuredQueryPlannerTest::snapshot),
            gateway,
            new JsonMapper(),
            q -> List.of(MetricDefinition.RETURNS));
    doReturn(new PlanDraft(Action.TREND, State.ALL_AUTHORIZED, "6M", "", View.AUTO))
        .when(gateway)
        .generate(any(), anyString());
    assertThat(limited.plan("net sales")).isEqualTo(Stopped.DEFINITION_UNAVAILABLE);
  }

  @Test
  void explicitOverrideFreezesDatesAndComparisonUsesCurrentSchema() {
    var first =
        (Candidate)
            ask("trend", new PlanDraft(Action.TREND, State.MAHARASHTRA, "6M", "", View.AUTO));
    var memory = new Memory(Fields.from(first.plan()), null);
    doReturn(
            new PlanDraft(Action.REFINE, State.KARNATAKA, "", "", View.AUTO),
            new PlanDraft(Action.COMPARE, State.INHERIT, "", "", View.AUTO),
            new PlanDraft(Action.DEFINE_CURRENT, State.ALL_AUTHORIZED, "", "", View.AUTO),
            new PlanDraft(Action.RANKING, State.ALL_AUTHORIZED, "1M", "3", View.AUTO))
        .when(gateway)
        .generate(any(), anyString());
    var changed = (Candidate) planner.plan("Karnataka instead", memory);
    assertThat(changed.applied())
        .contains(
            new AppliedValue("Shipping state", "Karnataka", Origin.REQUESTED),
            new AppliedValue("Metric", "Net revenue", Origin.INHERITED));
    var next = new Memory(Fields.from(changed.plan()), null);
    var comparison = (Candidate) planner.plan("Compare that with the same period last year", next);
    assertThat(comparison.plan()).isEqualTo(changed.plan());
    assertThat(comparison.previous().shippingState()).isEqualTo(ShippingState.KARNATAKA);
    assertThat(comparison.previous().startInclusive()).isEqualTo(LocalDate.of(2025, 6, 1));
    assertThat(comparison.previous().endExclusive()).isEqualTo(LocalDate.of(2025, 12, 1));
    assertThat(comparison.previous().schemaVersion()).isEqualTo("v1");
    assertThat(planner.plan("What does that mean?", next))
        .isEqualTo(new Definition(MetricDefinition.REVENUE));
    var fresh = (Candidate) planner.plan("Top 3 categories by return rate last month", next);
    assertThat(fresh.plan().shippingState()).isEqualTo(ShippingState.ALL_AUTHORIZED);
    verify(gateway)
        .generate(
            any(),
            argThat(
                input ->
                    input.contains("Karnataka instead")
                        && input.contains("2026-06-01/2026-11-30")
                        && !input.contains("6M")
                        && !input.contains("rowCount")));
  }

  @Test
  void answersPendingPeriodWithoutCarryingUnrelatedFields() {
    var pending =
        (Clarification)
            ask("rank", new PlanDraft(Action.RANKING, State.ALL_AUTHORIZED, "", "5", View.AUTO));
    doReturn(new PlanDraft(Action.ANSWER, State.INHERIT, "2026-06-01/2026-06-30", "", View.AUTO))
        .when(gateway)
        .generate(any(), anyString());
    var ranking = (Candidate) planner.plan("June 2026", new Memory(null, pending.pending()));
    assertThat(ranking.plan().limit()).isEqualTo(5);
    assertThat(ranking.plan().endExclusive()).isEqualTo(LocalDate.of(2026, 7, 1));
    assertThat(ranking.applied())
        .contains(new AppliedValue("Top categories", "5", Origin.INHERITED));
    assertThat(planner.plan("June 2026")).isInstanceOf(Clarification.class);
    doReturn(new PlanDraft(Action.COMPARE, State.INHERIT, "", "", View.AUTO))
        .when(gateway)
        .generate(any(), anyString());
    assertThat(planner.plan("Compare that")).isInstanceOf(Clarification.class);
    assertThat(planner.plan("Compare that", new Memory(Fields.from(ranking.plan()), null)))
        .isEqualTo(Stopped.UNSUPPORTED);
  }
}
