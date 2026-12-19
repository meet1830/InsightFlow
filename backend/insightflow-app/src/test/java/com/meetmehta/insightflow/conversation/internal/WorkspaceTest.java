package com.meetmehta.insightflow.conversation.internal;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.meetmehta.insightflow.analysis.api.QueryPlanner;
import com.meetmehta.insightflow.analytics.api.*;
import com.meetmehta.insightflow.analytics.api.QueryExecutor.*;
import com.meetmehta.insightflow.analytics.api.QueryPlan.*;
import com.meetmehta.insightflow.identity.api.UserKey;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = "ANALYTICS_STATES=MAHARASHTRA")
@AutoConfigureMockMvc
class WorkspaceTest {
  @Autowired MockMvc mvc;
  @Autowired AnalysisStore store;
  @Autowired JsonMapper json;

  @MockitoBean QueryPlanner planner;
  @MockitoBean QueryExecutor executor;
  static final String BASE = "/api/v1/analyses";
  static final LocalDate START = LocalDate.of(2026, 6, 1);
  static final QueryPlan PLAN =
      new QueryPlan(
          "version",
          Intent.TREND,
          Metric.NET_REVENUE,
          Grouping.ORDER_MONTH,
          ShippingState.MAHARASHTRA,
          START,
          START.plusMonths(1),
          Ordering.MONTH_ASC,
          1);
  static final List<Row> BATCH = List.of(new Revenue(START, BigDecimal.ZERO));
  static final Answer ANSWER =
      new Answer(PLAN, Set.of(ShippingState.MAHARASHTRA), "Revenue", "INR", "select ?", 1);

  private RequestPostProcessor analyst(String subject) {
    return oidcLogin()
        .idToken(t -> t.issuer("https://example.invalid").subject(subject))
        .authorities(new SimpleGrantedAuthority("ROLE_ANALYST"));
  }

  private String submit() throws Exception {
    var response =
        mvc.perform(
                post(BASE)
                    .with(analyst("a"))
                    .with(csrf())
                    .contentType("application/json")
                    .content("{\"question\":\"revenue\"}"))
            .andExpect(status().isAccepted())
            .andReturn()
            .getResponse();
    return BASE + "/" + json.readTree(response.getContentAsString()).get("analysisId").asString();
  }

  private String events(String path) throws Exception {
    var result =
        mvc.perform(get(path + "/events").with(analyst("a")))
            .andExpect(request().asyncStarted())
            .andReturn();
    result.getAsyncResult(5000);
    return result.getResponse().getContentAsString();
  }

  private void candidate() {
    when(planner.plan("revenue"))
        .thenReturn(new QueryPlanner.Candidate(PLAN, QueryPlanner.Chart.LINE, List.of()));
  }

  @Test
  void terminalSnapshotSurvivesReconnectWithoutReexecution() throws Exception {
    candidate();
    when(executor.execute(eq(PLAN), any()))
        .thenAnswer(
            call -> {
              Sink sink = call.getArgument(1);
              sink.onReady(() -> {});
              sink.onBatch(BATCH);
              return ANSWER;
            });
    String path = submit();
    assertThat(events(path)).contains("COMPLETED");
    assertThat(events(path)).contains("COMPLETED", "conversationId", "analysisId");
    mvc.perform(get(path + "/rows").with(analyst("a"))).andExpect(jsonPath("$[0].netInr").value(0));
    mvc.perform(post(path + "/cancel").with(csrf()).with(analyst("a")))
        .andExpect(jsonPath("$.stage").value("COMPLETED"));
    verify(planner, times(1)).plan("revenue");
  }

  @Test
  void foreignAndMissingResourcesAreIndistinguishable() throws Exception {
    when(planner.plan("revenue")).thenReturn(QueryPlanner.Stopped.DENIED);
    var path = submit();
    assertThat(events(path)).contains("DENIED");
    for (String suffix : List.of("", "/rows", "/events")) {
      mvc.perform(get(path + suffix).with(analyst("b"))).andExpect(status().isNotFound());
      mvc.perform(get(path + suffix)).andExpect(status().isUnauthorized());
      mvc.perform(get(path + suffix).with(user("admin").roles("ADMIN")))
          .andExpect(status().isForbidden());
    }
    mvc.perform(post(path + "/cancel").with(analyst("b")).with(csrf()))
        .andExpect(status().isNotFound());
    mvc.perform(post(path + "/cancel").with(analyst("a"))).andExpect(status().isForbidden());
    mvc.perform(post(BASE).with(analyst("a"))).andExpect(status().isForbidden());
    verifyNoInteractions(executor);
  }

  @Test
  void cancelAfterPreviewDiscardsBatchesAndWinsOverLateAnswer() throws Exception {
    candidate();
    var received = new CountDownLatch(1);
    var cancelled = new CountDownLatch(1);
    when(executor.execute(eq(PLAN), any()))
        .thenAnswer(
            call -> {
              Sink sink = call.getArgument(1);
              sink.onReady(cancelled::countDown);
              sink.onBatch(BATCH);
              received.countDown();
              cancelled.await(5, TimeUnit.SECONDS);
              return ANSWER;
            });
    var path = submit();
    assertThat(received.await(5, TimeUnit.SECONDS)).isTrue();
    mvc.perform(get(path).with(analyst("a")))
        .andExpect(jsonPath("$.details.preview[0].netInr").value(0));
    mvc.perform(get(path + "/rows").with(analyst("a"))).andExpect(status().isNotFound());
    for (int i = 0; i < 2; i++)
      mvc.perform(post(path + "/cancel").with(csrf()).with(analyst("a")))
          .andExpect(jsonPath("$.stage").value("CANCELLED"));
    assertThat(cancelled.getCount()).isZero();
    assertThat(events(path)).contains("CANCELLED").doesNotContain("netInr");
    assertThat(store.rows(Long.parseLong(path.substring(BASE.length() + 1)), 0)).isEmpty();
  }

  @Test
  void timeoutClearsProvisionalRows() throws Exception {
    candidate();
    when(executor.execute(eq(PLAN), any()))
        .thenAnswer(
            call -> {
              Sink sink = call.getArgument(1);
              sink.onBatch(BATCH);
              return Failure.TIMEOUT;
            });
    String path = submit();
    assertThat(events(path)).contains("TIMEOUT");
    assertThat(events(path)).doesNotContain("netInr");
    mvc.perform(get(path + "/rows").with(analyst("a"))).andExpect(status().isNotFound());
  }

  @Test
  void scopeReductionHidesSavedAnswer() throws Exception {
    candidate();
    when(executor.execute(eq(PLAN), any()))
        .thenReturn(
            new Answer(PLAN, Set.of(ShippingState.KARNATAKA), "Revenue", "INR", "select ?", 0));
    String path = submit();
    long id = Long.parseLong(path.substring(BASE.length() + 1));
    for (int attempt = 0; attempt < 100 && store.read(id).active(); attempt++) Thread.sleep(20);
    assertThat(store.read(id).stage()).isEqualTo(Analysis.Stage.EMPTY);
    mvc.perform(get(thread(path)).with(analyst("a")))
        .andExpect(jsonPath("$[0].stage").value("DENIED"))
        .andExpect(jsonPath("$[0].details.answer").doesNotExist());
    var empty = new QueryPlanner.Memory(null, null);
    when(planner.plan("next", empty)).thenReturn(QueryPlanner.Stopped.DENIED);
    var response =
        mvc.perform(reply(thread(path), path, "a")).andExpect(status().isAccepted()).andReturn();
    assertThat(
            events(
                BASE
                    + "/"
                    + json.readTree(response.getResponse().getContentAsString())
                        .get("analysisId")
                        .asString()))
        .contains("DENIED");
    verify(planner).plan("next", empty);
    mvc.perform(get(path).with(analyst("a"))).andExpect(status().isNotFound());
  }

  @Test
  void restartDiscardsUnconfirmedBatchesAndRejectsLatePublication() {
    long id =
        Long.parseLong(store.create(new UserKey("issuer", "subject"), "Interrupted").analysisId());
    store.advance(id, Analysis.Stage.EXECUTING, null, BATCH);
    assertThat(store.rows(id, 0)).hasSize(1);
    store.run(new org.springframework.boot.DefaultApplicationArguments("--index-glossary"));
    assertThat(store.read(id).active()).isTrue();
    assertThat(store.rows(id, 0)).hasSize(1);
    store.run(new org.springframework.boot.DefaultApplicationArguments());
    assertThat(store.rows(id, 0)).isEmpty();
    assertThat(
            store
                .advance(
                    id,
                    Analysis.Stage.COMPLETED,
                    new Analysis.Details(null, List.of(), QueryPlanner.Chart.LINE, ANSWER, null),
                    List.of())
                .stage())
        .isEqualTo(Analysis.Stage.FAILED);
  }

  @Test
  void planningCancellationPreventsExecution() throws Exception {
    var started = new CountDownLatch(1);
    var resume = new CountDownLatch(1);
    when(planner.plan("revenue"))
        .thenAnswer(
            call -> {
              started.countDown();
              resume.await(5, TimeUnit.SECONDS);
              return new QueryPlanner.Candidate(PLAN, QueryPlanner.Chart.LINE, List.of());
            });
    String path = submit();
    assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
    try {
      mvc.perform(post(path + "/cancel").with(csrf()).with(analyst("a")))
          .andExpect(jsonPath("$.stage").value("CANCELLED"));
    } finally {
      resume.countDown();
    }
    assertThat(events(path)).contains("CANCELLED");
    verifyNoInteractions(executor);
  }

  @Test
  void incompleteResultCannotBePublished() throws Exception {
    candidate();
    when(executor.execute(eq(PLAN), any())).thenReturn(ANSWER);
    var path = submit();
    assertThat(events(path)).contains("FAILED", "Incomplete result");
    mvc.perform(get(path + "/rows").with(analyst("a"))).andExpect(status().isNotFound());
  }

  @Test
  void definitionSurvivesSseAndReloadWithoutAnalyticsExecution() throws Exception {
    when(planner.plan("revenue")).thenReturn(new QueryPlanner.Definition(MetricDefinition.REVENUE));
    String path = submit();
    assertThat(events(path)).contains("DEFINITION", "original order month", "F003");
    mvc.perform(get(path).with(analyst("a")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.details.citation.revision").value(1));
    mvc.perform(get(path).with(analyst("b"))).andExpect(status().isNotFound());
    mvc.perform(get(path + "/rows").with(analyst("a"))).andExpect(status().isNotFound());
    verifyNoInteractions(executor);
  }

  private String thread(String path) {
    return BASE
        + "/threads/"
        + store.read(Long.parseLong(path.substring(BASE.length() + 1))).conversationId();
  }

  private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder reply(
      String thread, String path, String user) {
    return post(thread)
        .with(analyst(user))
        .with(csrf())
        .contentType("application/json")
        .content(
            json.writeValueAsString(
                Map.of("question", "next", "lastAnalysisId", path.substring(BASE.length() + 1))));
  }

  @Test
  void concurrentRepliesHaveOneWinnerAndHistoryRemainsIsolated() throws Exception {
    candidate();
    when(executor.execute(eq(PLAN), any()))
        .thenAnswer(
            call -> {
              call.<Sink>getArgument(1).onBatch(BATCH);
              return ANSWER;
            });
    var path = submit();
    assertThat(events(path)).contains("COMPLETED");
    var thread = thread(path);
    var expected = new QueryPlanner.Memory(QueryPlanner.Fields.from(PLAN), null);
    when(planner.plan("next", expected))
        .thenReturn(new QueryPlanner.Definition(MetricDefinition.REVENUE));
    mvc.perform(reply(thread, path, "b")).andExpect(status().isNotFound());
    mvc.perform(get(thread).with(analyst("b"))).andExpect(status().isNotFound());
    try (var pool = Executors.newFixedThreadPool(2)) {
      var barrier = new CyclicBarrier(2);
      Callable<Integer> append =
          () -> {
            barrier.await(5, TimeUnit.SECONDS);
            return mvc.perform(reply(thread, path, "a")).andReturn().getResponse().getStatus();
          };
      var x = pool.submit(append);
      var y = pool.submit(append);
      assertThat(List.of(x.get(), y.get())).containsExactlyInAnyOrder(202, 409);
    }
    var turns =
        mvc.perform(get(thread).with(analyst("a")))
            .andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].question").value("next"))
            .andExpect(jsonPath("$[0].turnNumber").value(2))
            .andReturn();
    var second =
        BASE
            + "/"
            + json.readTree(turns.getResponse().getContentAsString())
                .get(0)
                .get("analysisId")
                .asString();
    assertThat(events(second)).contains("DEFINITION");
    verify(planner).plan("next", expected);
    mvc.perform(get(second).with(analyst("b"))).andExpect(status().isNotFound());
    mvc.perform(get(thread + "?before=2").with(analyst("a")))
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].details.answer.rowCount").value(1));
    mvc.perform(reply(thread, path, "a")).andExpect(status().isConflict());
    mvc.perform(get(path + "/rows").with(analyst("a"))).andExpect(jsonPath("$[0].netInr").value(0));
  }

  @Test
  void secondQueryFailureDiscardsBothPeriods() throws Exception {
    var previous =
        new QueryPlan(
            "version",
            PLAN.intent(),
            PLAN.metric(),
            PLAN.groupBy(),
            PLAN.shippingState(),
            START.minusYears(1),
            START.minusYears(1).plusMonths(1),
            PLAN.ordering(),
            1);
    when(planner.plan("revenue"))
        .thenReturn(new QueryPlanner.Candidate(PLAN, QueryPlanner.Chart.LINE, List.of(), previous));
    when(executor.execute(eq(PLAN), any()))
        .thenAnswer(
            call -> {
              call.<Sink>getArgument(1).onBatch(BATCH);
              return ANSWER;
            });
    when(executor.execute(eq(previous), any())).thenReturn(Failure.TIMEOUT);
    var path = submit();
    assertThat(events(path)).contains("TIMEOUT");
    assertThat(store.rows(Long.parseLong(path.substring(BASE.length() + 1)), 0)).isEmpty();
    mvc.perform(get(path + "/rows").with(analyst("a"))).andExpect(status().isNotFound());
  }

  @Test
  void memorySurvivesPaginationAndIgnoresFailedTurnsAndOtherConversations() throws Exception {
    candidate();
    when(executor.execute(eq(PLAN), any()))
        .thenAnswer(
            call -> {
              call.<Sink>getArgument(1).onBatch(BATCH);
              return ANSWER;
            });
    var path = submit();
    assertThat(events(path)).contains("COMPLETED");
    String thread = thread(path);
    long conversation = Long.parseLong(thread.substring(thread.lastIndexOf('/') + 1));
    long last = Long.parseLong(path.substring(BASE.length() + 1));
    var pending =
        new QueryPlanner.Fields(
            Intent.RANKING, ShippingState.ALL_AUTHORIZED, "", "5", QueryPlanner.Reason.PERIOD);
    var draft = store.append(conversation, last, "Top five");
    last = Long.parseLong(draft.analysisId());
    store.advance(
        last,
        Analysis.Stage.CLARIFICATION,
        new Analysis.Details("Which period?", List.of(), null, null, null, null, null, pending),
        List.of());
    for (int index = 0; index < 10; index++) {
      last =
          Long.parseLong(
              store.append(conversation, last, "untrusted message " + index).analysisId());
      store.advance(
          last, Analysis.Stage.CANCELLED, Analysis.Details.message("cancelled"), List.of());
    }
    var other = submit();
    assertThat(events(other)).contains("COMPLETED");
    mvc.perform(reply(thread, other, "a")).andExpect(status().isNotFound());
    mvc.perform(get(thread).with(analyst("a")))
        .andExpect(jsonPath("$.length()").value(10))
        .andExpect(jsonPath("$[9].turnNumber").value(3));
    var memory = new QueryPlanner.Memory(QueryPlanner.Fields.from(PLAN), pending);
    when(planner.plan("next", memory)).thenReturn(QueryPlanner.Stopped.DENIED);
    var response =
        mvc.perform(reply(thread, BASE + "/" + last, "a"))
            .andExpect(status().isAccepted())
            .andReturn();
    assertThat(
            events(
                BASE
                    + "/"
                    + json.readTree(response.getResponse().getContentAsString())
                        .get("analysisId")
                        .asString()))
        .contains("DENIED");
    verify(planner).plan("next", memory);
  }
}
