package com.meetmehta.insightflow.analysis.internal;

import static com.meetmehta.insightflow.analysis.api.QueryPlanner.*;
import static com.meetmehta.insightflow.analysis.internal.PlanDraft.*;
import static com.meetmehta.insightflow.analytics.api.QueryPlan.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.meetmehta.insightflow.analysis.api.QueryPlanner;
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
  StructuredQueryPlannerTest.Security.class,
  JsonMapper.class
})
@WithMockUser(roles = "ANALYST")
class StructuredQueryPlannerTest {
  @EnableMethodSecurity
  static class Security {}

  @MockitoBean SchemaCatalog catalog;
  @MockitoBean ModelGateway gateway;
  @Autowired QueryPlanner planner;

  static SchemaCatalog.Snapshot snapshot() {
    return new SchemaCatalog.Snapshot(
        "v1",
        Instant.EPOCH,
        List.of("orders", "order_items", "regions", "products", "payments", "returns", "categories")
            .stream()
            .map(name -> new SchemaCatalog.Table(name, "private metadata", List.of()))
            .toList());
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
    verify(gateway).generate(any(), argThat(s -> !s.contains("private metadata")));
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
}
