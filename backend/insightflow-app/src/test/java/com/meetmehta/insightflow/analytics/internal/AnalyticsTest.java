package com.meetmehta.insightflow.analytics.internal;

import static org.assertj.core.api.Assertions.*;

import com.meetmehta.insightflow.DatabaseTest;
import java.math.BigDecimal;
import java.sql.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.GenericContainer;

class AnalyticsTest extends DatabaseTest {
  @Autowired
  @Qualifier("analyticsJdbc")
  JdbcTemplate reader;

  @Autowired JdbcTemplate app;

  @Autowired
  @Qualifier("postgres")
  GenericContainer<?> postgres;

  @Value("${analytics.url}")
  String analyticsUrl;

  @Value("${spring.datasource.url}")
  String appUrl;

  @Test
  void portfolioMonthBoundariesMatchForWallClockAndOffsetTimestamps() {
    assertThat(reader.queryForObject("SHOW TIME ZONE", String.class)).isEqualTo("Asia/Kolkata");
    for (String type : List.of("timestamp", "timestamptz")) {
      var count =
          reader.queryForObject(
              """
          SELECT count(*) FROM orders WHERE created_at >= %s '2026-11-01 00:00+05:30'
          AND created_at < %s '2026-12-01 00:00+05:30'
          """
                  .formatted(type, type),
              Integer.class);
      assertThat(count).isEqualTo(1775);
    }
  }

  @Test
  void latestFiveBreakTimestampTiesByDescendingId() {
    assertThat(
            reader.queryForList(
                "SELECT id FROM orders ORDER BY created_at DESC, id DESC LIMIT 5", Integer.class))
        .containsExactly(6993, 6943, 16476, 22972, 12460);
  }

  @Test
  void monthlyNetUsesOrderMonthAndAggregatesEachPaymentAndRefundOnlyOnce() {
    var totals =
        reader.queryForList(
            """
      WITH captures AS (
        SELECT order_id, sum(amount) AS paid FROM payments
        WHERE status='captured' GROUP BY order_id
      ), refunds AS (
        SELECT i.order_id, sum(r.refund) AS refunded
        FROM returns r JOIN order_items i ON i.id=r.item_id
        WHERE r.status='settled' GROUP BY i.order_id
      )
      SELECT to_char(o.created_at AT TIME ZONE 'Asia/Kolkata','YYYY-MM') AS month,
             sum(c.paid - coalesce(r.refunded,0)) AS net
      FROM orders o JOIN regions g ON g.id=o.region_id
      JOIN captures c ON c.order_id=o.id LEFT JOIN refunds r ON r.order_id=o.id
      WHERE o.status='completed' AND g.state='Maharashtra'
        AND ((o.created_at >= '2025-06-01 00:00+05:30' AND o.created_at < '2025-12-01 00:00+05:30')
          OR (o.created_at >= '2026-06-01 00:00+05:30' AND o.created_at < '2026-12-01 00:00+05:30'))
      GROUP BY 1 ORDER BY 1
      """);
    assertThat(totals).hasSize(12);
    var expected =
        List.of(
            "388996.50",
            "323082.70",
            "401034.95",
            "378104.90",
            "698019.75",
            "613261.90",
            "353071.50",
            "380308.60",
            "428906.15",
            "397381.50",
            "716229.35",
            "481851.80");
    for (int i = 0; i < 12; i++) {
      assertThat(totals.get(i))
          .containsEntry("month", String.format(Locale.ROOT, "%d-%02d", 2025 + i / 6, 6 + i % 6))
          .containsEntry("net", new BigDecimal(expected.get(i)));
    }
    assertThat(
            reader.queryForObject(
                """
      SELECT sum(p.amount-r.refund)>0 FROM payments p
      JOIN order_items i ON i.order_id=p.order_id JOIN returns r ON r.item_id=i.id
      WHERE p.order_id=37 AND p.status='captured' AND r.status='settled'
      """,
                Boolean.class))
        .isTrue();
  }

  @Test
  void categoryRatesUseOnlySettledUnitsOnCompletedOrders() {
    var rates =
        reader.queryForList(
            """
      WITH settled AS (
        SELECT item_id, sum(units) AS units FROM returns WHERE status='settled' GROUP BY item_id
      )
      SELECT p.category_id, coalesce(sum(s.units),0)::numeric/sum(i.units) AS rate
      FROM order_items i JOIN orders o ON o.id=i.order_id JOIN products p ON p.id=i.product_id
      LEFT JOIN settled s ON s.item_id=i.id WHERE o.status='completed'
      GROUP BY p.category_id HAVING sum(i.units)>0 ORDER BY rate DESC,p.category_id
      """);
    assertThat(rates)
        .extracting(row -> row.get("category_id"))
        .containsExactly(3, 8, 4, 6, 5, 7, 2, 1);
    assertThat((BigDecimal) rates.getFirst().get("rate"))
        .isBetween(new BigDecimal("0.09"), new BigDecimal("0.11"));
  }

  @Test
  void portfolioOrdersReconcileWithPaymentsAndWholeReturns() {
    assertThat(reader.queryForObject("SELECT count(*) FROM orders", Integer.class))
        .isEqualTo(25000);
    assertThat(
            reader.queryForObject(
                """
      WITH lines AS (
        SELECT i.order_id, sum(i.units*i.unit_price-i.discount_amount) cost,
               count(*) items, count(r.id) returned, count(distinct r.status) states,
               count(distinct r.created_at) requests,
               bool_or(r.units<>i.units OR r.refund<>i.units*i.unit_price-i.discount_amount) mismatch,
               min(r.created_at) requested, max(r.created_at) last_request, max(b.created_at) launched
        FROM order_items i JOIN products b ON b.id=i.product_id LEFT JOIN returns r ON r.item_id=i.id
        GROUP BY i.order_id)
      SELECT count(*) FROM orders o JOIN customers c ON c.id=o.customer_id
      LEFT JOIN lines l ON l.order_id=o.id LEFT JOIN payments p ON p.order_id=o.id
      WHERE l.cost IS NULL OR l.cost<=0 OR o.created_at<c.created_at OR o.created_at<l.launched
        OR o.created_at>='2026-12-01 00:00+05:30' OR o.delivered_at>='2026-12-01 00:00+05:30'
        OR (o.status='completed')<>(o.delivered_at IS NOT NULL)
        OR p.amount<>l.cost OR p.created_at<o.created_at
        OR (o.status='completed' AND p.status IS DISTINCT FROM 'captured')
        OR (o.status='cancelled' AND p.status='captured')
        OR (l.returned>0 AND (o.status<>'completed' OR l.items<>l.returned OR l.mismatch
          OR l.states<>1 OR l.requests<>1 OR l.requested<o.delivered_at
          OR l.last_request>='2026-12-01 00:00+05:30'))
      """,
                Integer.class))
        .isZero();
  }

  @Test
  void novemberDeclinesHaveDifferentDrivers() {
    var rows =
        reader.queryForList(
            """
        SELECT g.state, extract(year FROM o.created_at AT TIME ZONE 'Asia/Kolkata')::int AS year,
               count(*) AS volume, sum(p.amount) AS collected
        FROM orders o JOIN regions g ON g.id=o.region_id JOIN payments p ON p.order_id=o.id
        WHERE o.status='completed' AND p.status='captured' AND g.state IN ('Maharashtra','Karnataka')
          AND extract(month FROM o.created_at AT TIME ZONE 'Asia/Kolkata')=11
        GROUP BY 1,2 ORDER BY 1,2
        """);
    assertThat(rows)
        .extracting(
            r -> r.get("state"), r -> r.get("year"), r -> r.get("volume"), r -> r.get("collected"))
        .containsExactly(
            tuple("Karnataka", 2025, 300L, new BigDecimal("745016.60")),
            tuple("Karnataka", 2026, 300L, new BigDecimal("566227.85")),
            tuple("Maharashtra", 2025, 400L, new BigDecimal("663592.05")),
            tuple("Maharashtra", 2026, 300L, new BigDecimal("524240.90")));
  }

  @Test
  void anOldInstallationRequiresAnExplicitUpgrade() throws Exception {
    admin("insightflow_analytics", "ALTER TABLE orders RENAME COLUMN created_at TO placed_at");
    try {
      var check =
          postgres.execInContainer("psql", "-U", "insightflow", "-f", "/fixtures/setup.sql");
      assertThat(check.getExitCode()).isNotZero();
      assertThat(check.getStderr()).contains("Old analytics seed detected");
      assertThat(reader.queryForObject("SELECT count(placed_at) FROM orders", Integer.class))
          .isEqualTo(25000);
    } finally {
      admin("insightflow_analytics", "ALTER TABLE orders RENAME COLUMN placed_at TO created_at");
    }
  }

  @Test
  void databaseGrantsDenyChangesEvenWithoutJdbcReadOnly() throws Exception {
    var before = snapshot();
    try (var connection =
            DriverManager.getConnection(analyticsUrl, "analytics_reader", "demo-reader");
        var statement = connection.createStatement()) {
      for (String sql :
          List.of(
              "INSERT INTO regions VALUES (99,'Other')",
              "UPDATE regions SET state='Other' WHERE id=1",
              "DELETE FROM returns",
              "TRUNCATE returns",
              "CREATE TABLE extra(id int)",
              "CREATE TEMP TABLE extra(id int)")) {
        assertThatThrownBy(() -> statement.execute(sql))
            .isInstanceOfSatisfying(
                SQLException.class, ex -> assertThat(ex.getSQLState()).isEqualTo("42501"));
      }
    }
    assertThat(snapshot()).isEqualTo(before);
  }

  @Test
  void runtimeLoginsAreIsolated() {
    assertThat(app.queryForObject("SELECT current_user", String.class))
        .isEqualTo("insightflow_app");
    assertThat(reader.queryForObject("SELECT current_user", String.class))
        .isEqualTo("analytics_reader");
    denied(appUrl, "analytics_reader", "demo-reader", "42501");
    denied(analyticsUrl, "insightflow_app", "demo-app", "42501");
    denied(analyticsUrl, "analytics_reader", "wrong", "28P01");
  }

  @Test
  void invalidReaderCredentialsFailWithoutUsingApplicationStorage() {
    var config = new AnalyticsConfiguration();
    try (var pool = config.analyticsPool(analyticsUrl, "analytics_reader", "wrong")) {
      assertThatThrownBy(
              () ->
                  config
                      .analyticsJdbc(pool)
                      .queryForObject("SELECT current_database()", String.class))
          .rootCause()
          .isInstanceOfSatisfying(
              SQLException.class, ex -> assertThat(ex.getSQLState()).isEqualTo("28P01"));
    }
    assertThat(app.queryForObject("SELECT current_database()", String.class))
        .isEqualTo("insightflow");
  }

  private void denied(String url, String user, String password, String state) {
    assertThatThrownBy(
            () -> {
              try (var connection = DriverManager.getConnection(url, user, password)) {
                fail("Unexpected connection");
              }
            })
        .isInstanceOfSatisfying(
            SQLException.class, ex -> assertThat(ex.getSQLState()).isEqualTo(state));
  }

  @Test
  void futureOwnerTablesAreReadable() throws Exception {
    admin("insightflow_analytics", "SET ROLE analytics_owner; CREATE TABLE future_table(id int)");
    try {
      assertThat(reader.queryForList("SELECT id FROM future_table")).isEmpty();
    } finally {
      admin("insightflow_analytics", "DROP TABLE future_table");
    }
  }

  @Test
  void upgradeAndTwoRebuildsPreserveMembershipsAndFixtureValues() throws Exception {
    var before = snapshot();
    var ids = app.queryForList("SELECT id FROM membership ORDER BY id");
    assertThat(ids).isNotEmpty();
    admin(
        "insightflow",
        "ALTER TABLE membership OWNER TO insightflow; ALTER TABLE flyway_schema_history OWNER TO insightflow");
    for (int i = 0; i < 2; i++) {
      var result =
          postgres.execInContainer(
              "psql", "-U", "insightflow", "-v", "rebuild=1", "-f", "/fixtures/setup.sql");
      assertThat(result.getExitCode()).as(result.getStderr()).isZero();
      assertThat(snapshot()).isEqualTo(before);
      assertThat(app.queryForList("SELECT id FROM membership ORDER BY id")).isEqualTo(ids);
    }
  }

  private void admin(String database, String sql) throws Exception {
    var result = postgres.execInContainer("psql", "-U", "insightflow", "-d", database, "-c", sql);
    assertThat(result.getExitCode()).as(result.getStderr()).isZero();
  }

  private List<String> snapshot() {
    return List.of(
            "regions",
            "customers",
            "categories",
            "products",
            "orders",
            "order_items",
            "payments",
            "returns")
        .stream()
        .map(
            table ->
                reader.queryForObject(
                    "SELECT md5(json_agg(t ORDER BY id)::text) FROM " + table + " t", String.class))
        .toList();
  }
}
