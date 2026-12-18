package com.meetmehta.insightflow.analytics.internal;

import static com.meetmehta.insightflow.analytics.api.QueryExecutor.Failure.*;
import static com.meetmehta.insightflow.analytics.api.QueryPlan.*;

import com.meetmehta.insightflow.analytics.api.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class ExecutionPolicy implements AnalysisScope {
  private final Set<ShippingState> grants;

  ExecutionPolicy(@Value("${ANALYTICS_STATES:MAHARASHTRA,KARNATAKA}") Set<ShippingState> grants) {
    this.grants = Set.copyOf(grants);
    if (grants.contains(ShippingState.ALL_AUTHORIZED))
      throw new IllegalArgumentException("State grants must be concrete");
  }

  @Override
  public boolean covers(Set<ShippingState> states) {
    return !states.isEmpty() && grants.containsAll(states);
  }

  QueryExecutor.Failure reject(QueryPlan p, SchemaCatalog.Snapshot snapshot) {
    if (p == null
        || p.schemaVersion() == null
        || p.schemaVersion().isBlank()
        || p.shippingState() == null
        || p.startInclusive() == null
        || p.endExclusive() == null
        || p.startInclusive().getYear() < 1
        || !p.startInclusive().isBefore(p.endExclusive())
        || p.endExclusive().isAfter(LocalDate.of(10000, 1, 1))
        || !supported(p)) return INVALID;
    if (grants.isEmpty()
        || (p.shippingState() != ShippingState.ALL_AUTHORIZED
            && !grants.contains(p.shippingState()))) return DENIED;
    if (snapshot == null) return SCHEMA_UNAVAILABLE;
    if (!p.schemaVersion().equals(snapshot.version())) return STALE_SCHEMA;
    if (!approvedSchema(snapshot)) return SCHEMA_UNAVAILABLE;
    return null;
  }

  Set<ShippingState> states(QueryPlan p) {
    return p.shippingState() == ShippingState.ALL_AUTHORIZED ? grants : Set.of(p.shippingState());
  }

  private boolean supported(QueryPlan p) {
    if (p.intent() == Intent.TREND) {
      long months =
          ChronoUnit.MONTHS.between(
                  YearMonth.from(p.startInclusive()), YearMonth.from(p.endExclusive().minusDays(1)))
              + 1;
      return p.metric() == Metric.NET_REVENUE
          && p.groupBy() == Grouping.ORDER_MONTH
          && p.ordering() == Ordering.MONTH_ASC
          && p.limit() == months;
    }
    return p.intent() == Intent.RANKING
        && p.metric() == Metric.UNIT_RETURN_RATE
        && p.groupBy() == Grouping.CATEGORY
        && p.ordering() == Ordering.RATE_DESC_CATEGORY_ID_ASC
        && p.limit() > 0;
  }

  private boolean approvedSchema(SchemaCatalog.Snapshot snapshot) {
    var columns = new HashMap<String, Set<String>>();
    for (var table : snapshot.tables()) {
      var names = new HashSet<String>();
      if (columns.put(table.name(), names) != null) return false;
      for (var column : table.columns()) {
        if (!names.add(column.name())
            || !Objects.equals(
                PostgresDiscovery.REFERENCES.get(table.name() + "." + column.name()),
                column.references())) return false;
      }
    }
    return PostgresDiscovery.COLUMNS.equals(columns);
  }
}
