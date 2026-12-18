package com.meetmehta.insightflow.analytics.api;

import com.meetmehta.insightflow.analytics.api.QueryPlan.Metric;
import java.util.List;

/** Git-managed calculation contracts. Increment the revision for any content change. */
public record MetricDefinition(
    Metric metric, int revision, String title, String aliases, String text, String source) {
  public static final MetricDefinition REVENUE =
      new MetricDefinition(
          Metric.NET_REVENUE,
          1,
          "Net revenue",
          "net sales, sales after refunds",
          "For completed orders, subtract settled refunds from captured payments (INR). Ignore failed payments and pending refunds. Attribute later refunds to the original order month, using Asia/Kolkata dates.",
          "F003 · Net revenue · docs/features/F003-synthetic-analytics-dataset.md");
  public static final MetricDefinition RETURNS =
      new MetricDefinition(
          Metric.UNIT_RETURN_RATE,
          1,
          "Category unit return rate",
          "category return rate, share of units returned",
          "Divide settled returned units by purchased units on completed orders in each category for the order period. Count partial returns by quantity. Omit categories without eligible units and rank by the unrounded rate.",
          "F003 · Category return rate · docs/features/F003-synthetic-analytics-dataset.md");
  public static final List<MetricDefinition> CURRENT = List.of(REVENUE, RETURNS);

  public static MetricDefinition forMetric(Metric metric) {
    return switch (metric) {
      case NET_REVENUE -> REVENUE;
      case UNIT_RETURN_RATE -> RETURNS;
    };
  }
}
