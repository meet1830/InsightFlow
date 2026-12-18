package com.meetmehta.insightflow.analytics.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

public interface QueryExecutor {
  /** Synchronous. Discard provisional batches unless execution returns an Answer. */
  Result execute(QueryPlan candidate, Sink sink);

  interface Sink {
    /** Receives a cancellation action that another thread can invoke for this execution only. */
    default void onReady(Runnable cancel) {}

    void onBatch(List<Row> rows);
  }

  sealed interface Row permits Revenue, ReturnRate {}

  record Revenue(LocalDate month, BigDecimal netInr) implements Row {}

  record ReturnRate(String category, BigDecimal percent) implements Row {}

  sealed interface Result permits Answer, Failure {}

  record Answer(
      QueryPlan plan,
      Set<QueryPlan.ShippingState> effectiveStates,
      String definition,
      String unit,
      String sql,
      int rowCount)
      implements Result {
    public Answer {
      effectiveStates = Set.copyOf(effectiveStates);
    }

    public boolean empty() {
      return rowCount == 0;
    }
  }

  enum Failure implements Result {
    INVALID,
    DENIED,
    SCHEMA_UNAVAILABLE,
    STALE_SCHEMA,
    TIMEOUT,
    CANCELLED,
    EXECUTION_FAILED
  }
}
