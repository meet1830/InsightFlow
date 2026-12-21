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
  void latestFiveBreakTimestampTiesByDescendingId() {
    assertThat(
            reader.queryForList(
                "SELECT id FROM orders ORDER BY placed_at DESC, id DESC LIMIT 5", Integer.class))
        .containsExactly(14, 13, 15, 12, 11);
  }

  @Test
  void readerSeesRelationshipsAndDescriptions() {
    assertThat(
            reader.queryForObject(
                """
      SELECT count(*) FROM pg_constraint WHERE connamespace='public'::regnamespace AND contype='f'
      """,
                Integer.class))
        .isEqualTo(7);
    assertThat(
            reader.queryForObject(
                """
      SELECT col_description('orders'::regclass, attnum) FROM pg_attribute
      WHERE attrelid = 'orders'::regclass AND attname = 'region_id'
      """,
                String.class))
        .isEqualTo("Shipping region at purchase");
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
      SELECT to_char(o.placed_at AT TIME ZONE 'Asia/Kolkata','YYYY-MM') AS month,
             sum(c.paid - coalesce(r.refunded,0)) AS net
      FROM orders o JOIN regions g ON g.id=o.region_id
      JOIN captures c ON c.order_id=o.id LEFT JOIN refunds r ON r.order_id=o.id
      WHERE o.status='completed' AND g.state='Maharashtra'
        AND ((o.placed_at >= '2025-06-01 00:00+05:30' AND o.placed_at < '2025-12-01 00:00+05:30')
          OR (o.placed_at >= '2026-06-01 00:00+05:30' AND o.placed_at < '2026-12-01 00:00+05:30'))
      GROUP BY 1 ORDER BY 1
      """);
    assertThat(totals).hasSize(12);
    for (int i = 0; i < 12; i++) {
      String expected =
          switch (i) {
            case 5 -> "550.00";
            case 11 -> "240.50";
            default -> "100.00";
          };
      assertThat(totals.get(i))
          .containsEntry("month", String.format(Locale.ROOT, "%d-%02d", 2025 + i / 6, 6 + i % 6))
          .containsEntry("net", new BigDecimal(expected));
    }
    assertThat(
            reader.queryForObject(
                """
      SELECT sum(p.amount-r.refund) FROM payments p
      JOIN order_items i ON i.order_id=p.order_id JOIN returns r ON r.item_id=i.id
      WHERE p.order_id=12 AND p.status='captured' AND r.status='settled'
      """,
                BigDecimal.class))
        .isEqualByComparingTo("481");
  }

  @Test
  void categoryRatesExcludeUnpurchasedCategoriesAndPendingReturns() {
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
    assertThat(rates).extracting(row -> row.get("category_id")).containsExactly(2, 3, 1);
    assertThat(rates)
        .extracting(row -> ((BigDecimal) row.get("rate")).stripTrailingZeros())
        .containsExactly(new BigDecimal("0.5"), new BigDecimal("0.5"), BigDecimal.ZERO);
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
                    "SELECT json_agg(t ORDER BY id)::text FROM " + table + " t", String.class))
        .toList();
  }
}
