package com.meetmehta.insightflow.analytics.internal;

import static com.meetmehta.insightflow.analytics.api.QueryExecutor.Failure.*;

import com.meetmehta.insightflow.analytics.api.*;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.*;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class ReadOnlyQueryExecutor implements QueryExecutor {
  private final SchemaService catalog;
  private final ExecutionPolicy policy;
  private final TransactionTemplate transaction;
  private final JdbcTemplate jdbc;
  private final int batchSize;
  private final int timeoutMs;

  ReadOnlyQueryExecutor(
      SchemaService catalog,
      ExecutionPolicy policy,
      @Qualifier("analyticsDataSource") HikariDataSource pool,
      @Value("${ANALYTICS_BATCH_SIZE:500}") int batchSize,
      @Value("${ANALYTICS_STATEMENT_TIMEOUT_MS:3000}") int timeoutMs) {
    if (batchSize < 1 || timeoutMs < 1)
      throw new IllegalArgumentException("Positive fetch size and timeout required");
    this.catalog = catalog;
    this.policy = policy;
    this.batchSize = batchSize;
    this.timeoutMs = timeoutMs;
    jdbc = new JdbcTemplate(pool);
    // PostgreSQL cursor fetching requires a transaction and a positive fetch size.
    transaction = new TransactionTemplate(new DataSourceTransactionManager(pool));
    transaction.setReadOnly(true);
    transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  @Override
  @PreAuthorize("hasRole('ANALYST')")
  public Result execute(QueryPlan plan, Sink sink) {
    var snapshot = catalog.published();
    var rejection = policy.reject(plan, snapshot);
    if (rejection != null) return rejection;
    var states = policy.states(plan);
    var query = plan.intent() == QueryPlan.Intent.TREND ? AnalysisSql.TREND : AnalysisSql.RANKING;
    var cancellation = new Cancellation();
    try {
      sink.onReady(cancellation::cancel);
      if (cancellation.cancelled) return CANCELLED;
      if (catalog.published() != snapshot) return STALE_SCHEMA;
      var count =
          transaction.execute(
              status -> {
                jdbc.queryForObject(
                    "select set_config('statement_timeout', ?, true)",
                    String.class,
                    timeoutMs + "ms");
                PreparedStatementCallback<Integer> read =
                    statement -> readBatches(statement, plan, states, query, sink, cancellation);
                return jdbc.execute(query.sql, read);
              });
      if (cancellation.cancelled) return CANCELLED;
      return new Answer(plan, states, query.definition, query.unit, query.sql, count);
    } catch (RuntimeException failure) {
      if (cancellation.cancelled) return CANCELLED;
      for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
        if (cause instanceof SQLException sql && "57014".equals(sql.getSQLState())) return TIMEOUT;
      }
      return EXECUTION_FAILED;
    }
  }

  private int readBatches(
      PreparedStatement statement,
      QueryPlan plan,
      Set<QueryPlan.ShippingState> states,
      AnalysisSql query,
      Sink sink,
      Cancellation cancellation)
      throws SQLException {
    var names = states.stream().map(ReadOnlyQueryExecutor::stateName).toArray(String[]::new);
    var array = statement.getConnection().createArrayOf("text", names);
    try {
      statement.setArray(1, array);
      statement.setObject(2, plan.startInclusive());
      statement.setObject(3, plan.endExclusive());
      statement.setInt(4, plan.limit());
      statement.setFetchSize(batchSize);
      cancellation.attach(statement);
      if (cancellation.cancelled) return 0;
      try (var rows = statement.executeQuery()) {
        return deliver(rows, query, sink, cancellation);
      }
    } finally {
      cancellation.attach(null);
      array.free();
    }
  }

  private int deliver(ResultSet rows, AnalysisSql query, Sink sink, Cancellation cancellation)
      throws SQLException {
    var batch = new ArrayList<Row>();
    int count = 0;
    while (!cancellation.cancelled && rows.next()) {
      batch.add(query.read(rows));
      count++;
      if (batch.size() == batchSize) {
        sink.onBatch(List.copyOf(batch));
        batch.clear();
      }
    }
    if (!cancellation.cancelled && !batch.isEmpty()) sink.onBatch(List.copyOf(batch));
    return count;
  }

  private static String stateName(QueryPlan.ShippingState state) {
    return switch (state) {
      case MAHARASHTRA -> "Maharashtra";
      case KARNATAKA -> "Karnataka";
      case ALL_AUTHORIZED -> throw new IllegalArgumentException("Unresolved scope");
    };
  }

  private static final class Cancellation {
    private volatile boolean cancelled;
    private Statement active;

    synchronized void attach(Statement statement) {
      active = statement;
    }

    synchronized void cancel() {
      if (cancelled) return;
      cancelled = true;
      if (active != null) {
        try {
          active.cancel();
        } catch (SQLException ignored) {
          /* The transaction timeout still bounds a blocked statement. */
        }
      }
    }
  }
}
