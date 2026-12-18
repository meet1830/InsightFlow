package com.meetmehta.insightflow.analysis.internal;

import static com.meetmehta.insightflow.analysis.internal.PlanDraft.*;
import static com.meetmehta.insightflow.analytics.api.QueryExecutor.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.meetmehta.insightflow.analysis.api.QueryPlanner;
import com.meetmehta.insightflow.analytics.api.*;
import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(
    properties = {
      "ANALYTICS_BATCH_SIZE=2",
      "ANALYTICS_STATEMENT_TIMEOUT_MS=750",
      "ANALYTICS_POOL_SIZE=1"
    })
@WithMockUser(roles = "ANALYST")
class QueryExecutionIT {
  @MockitoBean ModelGateway gateway;
  @Autowired QueryPlanner planner;
  @Autowired QueryExecutor executor;

  private QueryPlan plan(State state, String period, String size) {
    var draft =
        new PlanDraft(
            size.isEmpty() ? Action.TREND : Action.RANKING, state, period, size, View.AUTO);
    doReturn(draft).when(gateway).generate(any(), anyString());
    return ((QueryPlanner.Candidate) planner.plan("Fixture question")).plan();
  }

  @Test
  void planningIncludesEveryDiscoveredTableColumnAndJoin() {
    plan(State.MAHARASHTRA, "6M", "");
    var input = ArgumentCaptor.forClass(String.class);
    verify(gateway).generate(any(), input.capture());
    var tables = new JsonMapper().readTree(input.getValue()).get("schema");
    assertThat(tables.size()).isEqualTo(8);
    var columns = new HashSet<String>();
    var joins = new HashSet<String>();
    for (var table : tables) {
      for (var column : table.get("columns")) {
        var key = table.get("name").asString() + "." + column.get("name").asString();
        columns.add(key);
        if (column.hasNonNull("references"))
          joins.add(key + "->" + column.get("references").asString());
      }
    }
    assertThat(columns)
        .hasSize(29)
        .contains("returns.refund_amount", "payments.amount", "customers.segment");
    assertThat(joins)
        .hasSize(7)
        .contains("returns.item_id->order_items.id", "orders.shipping_region_id->regions.id");
  }

  @Test
  void revenueMatchesReferenceAcrossBatches() {
    var batches = new ArrayList<List<Row>>();
    var answer = (Answer) executor.execute(plan(State.MAHARASHTRA, "6M", ""), batches::add);
    assertThat(answer.rowCount()).isEqualTo(6);
    assertThat(answer.sql()).contains("LIMIT ?").doesNotContain("Maharashtra");
    assertThat(batches).extracting(List::size).containsExactly(2, 2, 2);
    var rows = batches.stream().flatMap(List::stream).toList();
    var expected = List.of("600.00", "500.00", "300.00", "200.00", "300.00", "240.50");
    for (int i = 0; i < 6; i++)
      assertThat(rows.get(i))
          .isEqualTo(new Revenue(LocalDate.of(2026, i + 6, 1), new BigDecimal(expected.get(i))));
    assertThat(executor.execute(plan(State.ALL_AUTHORIZED, "36M", ""), batch -> {}))
        .isInstanceOf(Answer.class);
  }

  @Test
  void distinguishesEmptyZeroAndSnapshotBoundary() {
    var rows = new ArrayList<Row>();
    var zero =
        (Answer) executor.execute(plan(State.KARNATAKA, "2026-06-01/2026-06-30", ""), rows::addAll);
    assertThat(zero.empty()).isFalse();
    assertThat(((Revenue) rows.getFirst()).netInr()).isZero();
    assertEmpty(State.KARNATAKA, "2026-07-01/2026-07-31");
    assertEmpty(State.ALL_AUTHORIZED, "2026-12-01/2026-12-31");
  }

  private void assertEmpty(State state, String period) {
    var answer =
        (Answer) executor.execute(plan(state, period, ""), batch -> fail("Unexpected batch"));
    assertThat(answer.empty()).isTrue();
  }

  @Test
  void ranksByRawRateAndReturnsOnlyAvailableCategories() {
    var rows = new ArrayList<Row>();
    var answer = (Answer) executor.execute(plan(State.MAHARASHTRA, "6M", "100"), rows::addAll);
    assertThat(answer.plan().limit()).isEqualTo(100);
    assertThat(rows.stream().map(ReturnRate.class::cast).map(ReturnRate::category))
        .containsExactly("Electronics", "Apparel", "Footwear", "Home", "Beauty", "Sports", "Books");
    assertThat(rows.stream().map(ReturnRate.class::cast).map(ReturnRate::percent))
        .containsExactlyElementsOf(
            List.of("100.00", "66.67", "50.00", "25.00", "20.00", "20.00", "0.00").stream()
                .map(BigDecimal::new)
                .toList());
    assertThat(
            ((Answer) executor.execute(plan(State.MAHARASHTRA, "6M", "1"), batch -> {})).rowCount())
        .isOne();
  }

  @Test
  void cancellationAndConsumerFailureReleaseTheSingleConnection() {
    var query = plan(State.MAHARASHTRA, "6M", "");
    var sink =
        new Sink() {
          Runnable cancel;
          int batches;

          public void onReady(Runnable action) {
            cancel = action;
          }

          public void onBatch(List<Row> rows) {
            batches++;
            cancel.run();
          }
        };
    assertThat(executor.execute(query, sink)).isEqualTo(Failure.CANCELLED);
    assertThat(sink.batches).isOne();
    assertThat(
            executor.execute(
                query,
                rows -> {
                  throw new IllegalStateException();
                }))
        .isEqualTo(Failure.EXECUTION_FAILED);
    assertThat(executor.execute(query, rows -> {})).isInstanceOf(Answer.class);
  }

  @Test
  void blockedReadTimesOutAndPoolRecovers() throws Exception {
    var query = plan(State.MAHARASHTRA, "6M", "");
    try (var owner =
            DriverManager.getConnection(
                System.getenv("ANALYTICS_URL"), "postgres", System.getenv("DISCOVERY_TEST_OWNER"));
        var lock = owner.createStatement()) {
      owner.setAutoCommit(false);
      lock.execute("LOCK TABLE analytics.orders IN ACCESS EXCLUSIVE MODE");
      assertThat(executor.execute(query, rows -> fail("Unexpected batch")))
          .isEqualTo(Failure.TIMEOUT);
      owner.rollback();
    }
    assertThat(executor.execute(query, rows -> {})).isInstanceOf(Answer.class);
  }
}
