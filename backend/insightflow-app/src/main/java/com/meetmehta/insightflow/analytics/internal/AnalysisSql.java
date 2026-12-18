package com.meetmehta.insightflow.analytics.internal;

import com.meetmehta.insightflow.analytics.api.QueryExecutor.*;
import java.sql.*;
import java.time.LocalDate;

enum AnalysisSql {
  TREND(
      "Captured payments less settled refunds by completed order month",
      "INR",
      """
 , captures AS (
   SELECT order_id, sum(amount) AS paid FROM analytics.payments
   WHERE status = 'captured' GROUP BY order_id
 ), refunds AS (
   SELECT i.order_id, sum(r.refund_amount) AS refunded
   FROM analytics.order_items i JOIN settled r ON r.item_id = i.id
   GROUP BY i.order_id
 )
 SELECT date_trunc('month', o.placed_at AT TIME ZONE 'Asia/Kolkata')::date AS month_start,
        sum(c.paid - coalesce(f.refunded, 0)) AS net_inr
 FROM eligible o JOIN captures c ON c.order_id = o.id
 LEFT JOIN refunds f ON f.order_id = o.id
 GROUP BY month_start ORDER BY month_start LIMIT ?
 """),
  RANKING(
      "Settled returned units divided by units purchased on completed orders",
      "%",
      """
 , returned AS (
   SELECT item_id, sum(quantity) AS units FROM settled GROUP BY item_id
 ), rates AS (
   SELECT c.id, c.name, coalesce(sum(r.units), 0) / sum(i.quantity) AS rate
   FROM eligible o JOIN analytics.order_items i ON i.order_id = o.id
   JOIN analytics.products p ON p.id = i.product_id
   JOIN analytics.categories c ON c.id = p.category_id
   LEFT JOIN returned r ON r.item_id = i.id
   GROUP BY c.id, c.name
 )
 SELECT name, round(rate * 100, 2) AS percent
 FROM rates ORDER BY rate DESC, id LIMIT ?
 """);

  final String definition;
  final String unit;
  final String sql;

  AnalysisSql(String definition, String unit, String calculation) {
    this.definition = definition;
    this.unit = unit;
    // One snapshot cutoff applies even when the requested range extends into December.
    this.sql =
        """
 WITH eligible AS (
   SELECT o.id, o.placed_at
   FROM analytics.orders o JOIN analytics.regions s ON s.id = o.shipping_region_id
   WHERE o.status = 'completed' AND s.state_name = ANY (?)
     AND o.placed_at >= (?::date::timestamp AT TIME ZONE 'Asia/Kolkata')
     AND o.placed_at < (?::date::timestamp AT TIME ZONE 'Asia/Kolkata')
     AND o.placed_at < TIMESTAMPTZ '2026-12-01 00:00+05:30'
 ), settled AS (
   SELECT item_id, quantity, refund_amount FROM analytics.returns
   WHERE status = 'settled' AND settled_at < TIMESTAMPTZ '2026-12-01 00:00+05:30'
 )
 """
            + calculation;
  }

  Row read(ResultSet rows) throws SQLException {
    return switch (this) {
      case TREND ->
          new Revenue(
              rows.getObject("month_start", LocalDate.class), rows.getBigDecimal("net_inr"));
      case RANKING -> new ReturnRate(rows.getString("name"), rows.getBigDecimal("percent"));
    };
  }
}
