package com.meetmehta.insightflow.analytics.api;

import java.util.Set;

/** Recheck saved results against the same grants used for query execution. */
public interface AnalysisScope {
  boolean covers(Set<QueryPlan.ShippingState> states);
}
