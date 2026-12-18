package com.meetmehta.insightflow.analytics.internal;

import static com.meetmehta.insightflow.analytics.api.QueryExecutor.Failure.*;
import static com.meetmehta.insightflow.analytics.api.QueryPlan.*;
import static com.meetmehta.insightflow.analytics.api.QueryPlan.ShippingState.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.meetmehta.insightflow.analytics.api.*;
import com.meetmehta.insightflow.analytics.api.SchemaCatalog.*;
import com.zaxxer.hikari.HikariDataSource;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

@SpringJUnitConfig({
  ReadOnlyQueryExecutor.class,
  ExecutionPolicy.class,
  ExecutionPolicyTest.Security.class
})
@TestPropertySource(properties = "ANALYTICS_STATES=MAHARASHTRA")
class ExecutionPolicyTest {
  @EnableMethodSecurity
  static class Security {}

  @MockitoBean SchemaService catalog;

  @MockitoBean(name = "analyticsDataSource")
  HikariDataSource pool;

  @Autowired QueryExecutor executor;
  @Autowired ExecutionPolicy policy;

  private QueryPlan trend(ShippingState state, int limit, Ordering ordering) {
    return new QueryPlan(
        "v1",
        Intent.TREND,
        Metric.NET_REVENUE,
        Grouping.ORDER_MONTH,
        state,
        LocalDate.of(2026, 1, 31),
        LocalDate.of(2026, 2, 2),
        ordering,
        limit);
  }

  private final QueryPlan valid = trend(ALL_AUTHORIZED, 2, Ordering.MONTH_ASC);

  @Test
  @WithMockUser(roles = "ANALYST")
  void unavailableConnectionReturnsSafeFailure() throws Exception {
    var tables = fixture(false);
    when(catalog.published()).thenReturn(new Snapshot("v1", Instant.EPOCH, tables));
    when(pool.getConnection()).thenThrow(new java.sql.SQLException("private connection details"));
    assertThat(executor.execute(valid, rows -> fail("Unexpected batch")))
        .isEqualTo(EXECUTION_FAILED);
    verify(pool).getConnection();
  }

  @Test
  @WithMockUser(roles = "ANALYST")
  void refreshBeforeExecutionInvalidatesCandidate() {
    when(catalog.published())
        .thenReturn(new Snapshot("v1", Instant.EPOCH, fixture(false)))
        .thenReturn(null);
    assertThat(executor.execute(valid, rows -> {})).isEqualTo(STALE_SCHEMA);
    noDatabaseAccess();
  }

  private void assertRoleDenied() {
    assertThatThrownBy(() -> executor.execute(valid, rows -> {}))
        .isInstanceOfAny(
            AccessDeniedException.class, AuthenticationCredentialsNotFoundException.class);
    verifyNoInteractions(catalog);
    noDatabaseAccess();
  }

  private void noDatabaseAccess() {
    try {
      verify(pool, never()).getConnection();
    } catch (java.sql.SQLException e) {
      throw new AssertionError(e);
    }
  }

  @Test
  void anonymousDenied() {
    assertRoleDenied();
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void adminAloneDenied() {
    assertRoleDenied();
  }

  @Test
  @WithMockUser(roles = "VIEWER")
  void viewerDenied() {
    assertRoleDenied();
  }

  @Test
  @WithMockUser(roles = "ANALYST")
  void rejectsMalformedOrOutOfScopeBeforeBorrowing() {
    assertThat(policy.states(valid)).containsExactly(MAHARASHTRA);
    assertThat(new ExecutionPolicy(Set.of()).reject(valid, null)).isEqualTo(DENIED);
    assertThat(executor.execute(trend(KARNATAKA, 2, Ordering.MONTH_ASC), rows -> {}))
        .isEqualTo(DENIED);
    assertThat(executor.execute(null, rows -> {})).isEqualTo(INVALID);
    assertThat(executor.execute(trend(MAHARASHTRA, 1, Ordering.MONTH_ASC), rows -> {}))
        .isEqualTo(INVALID);
    assertThat(
            executor.execute(trend(MAHARASHTRA, 2, Ordering.RATE_DESC_CATEGORY_ID_ASC), rows -> {}))
        .isEqualTo(INVALID);
    noDatabaseAccess();
  }

  @Test
  @WithMockUser(roles = "ANALYST")
  void requiresCurrentPublishedSchemaAndApprovedJoins() {
    assertThat(executor.execute(valid, rows -> {})).isEqualTo(SCHEMA_UNAVAILABLE);
    when(catalog.published()).thenReturn(new Snapshot("v2", Instant.EPOCH, List.of()));
    assertThat(executor.execute(valid, rows -> {})).isEqualTo(STALE_SCHEMA);
    var tables = fixture(true);
    when(catalog.published()).thenReturn(new Snapshot("v1", Instant.EPOCH, tables));
    assertThat(executor.execute(valid, rows -> {})).isEqualTo(SCHEMA_UNAVAILABLE);
    noDatabaseAccess();
  }

  private List<Table> fixture(boolean missingJoin) {
    return PostgresDiscovery.COLUMNS.entrySet().stream()
        .map(
            entry ->
                new Table(
                    entry.getKey(),
                    "",
                    entry.getValue().stream()
                        .map(
                            name ->
                                new Column(
                                    name,
                                    "",
                                    "",
                                    false,
                                    false,
                                    false,
                                    missingJoin && name.equals("shipping_region_id")
                                        ? null
                                        : PostgresDiscovery.REFERENCES.get(
                                            entry.getKey() + "." + name)))
                        .toList()))
        .toList();
  }
}
