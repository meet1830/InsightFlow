package com.meetmehta.insightflow.analytics.api;

import java.time.LocalDate;

/** Untrusted candidate. Execution must independently check scope, schema and limits. */
public record QueryPlan(
    String schemaVersion,
    Intent intent,
    Metric metric,
    Grouping groupBy,
    ShippingState shippingState,
    LocalDate startInclusive,
    LocalDate endExclusive,
    Ordering ordering,
    int limit) {
  public enum Intent {
    TREND,
    RANKING
  }

  public enum Metric {
    NET_REVENUE,
    UNIT_RETURN_RATE
  }

  public enum Grouping {
    ORDER_MONTH,
    CATEGORY
  }

  public enum ShippingState {
    ALL_AUTHORIZED,
    MAHARASHTRA,
    KARNATAKA
  }

  public enum Ordering {
    MONTH_ASC,
    RATE_DESC_CATEGORY_ID_ASC
  }
}
