package com.meetmehta.insightflow.execution.api;

import com.meetmehta.insightflow.identity.api.Access;
import com.meetmehta.insightflow.validation.api.SqlValidator.ValidatedQuery;
import com.meetmehta.insightflow.work.api.Cancellation;
import io.micrometer.core.instrument.MeterRegistry;
import java.sql.*;
import java.time.*;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.*;
import org.springframework.stereotype.Service;

@Service
public final class QueryExecutor {
  private static final int TIMEOUT_MS = 30_000;
  private static final int ROW_LIMIT = 10_000;
  private final Access access;
  private final DataSource reader;
  private final int timeoutMs;

  private final MeterRegistry metrics;

  @Autowired
  public QueryExecutor(
      Access access, @Qualifier("analyticsPool") DataSource reader, MeterRegistry metrics) {
    this(access, reader, TIMEOUT_MS, metrics);
  }

  QueryExecutor(Access access, DataSource reader, int timeoutMs, MeterRegistry metrics) {
    this.metrics = metrics;
    if (timeoutMs < 1 || timeoutMs > TIMEOUT_MS) throw new IllegalArgumentException();
    this.access = access;
    this.reader = reader;
    this.timeoutMs = timeoutMs;
  }

  public sealed interface Outcome permits Table, Failure {}

  public enum Failure implements Outcome {
    TIMEOUT,
    ACCESS_DENIED,
    MISSING_OBJECT,
    DIVISION_BY_ZERO,
    SCHEMA_CHANGED,
    SOURCE_UNAVAILABLE,
    UNSUPPORTED_TYPE,
    EXECUTION_FAILED
  }

  public record Column(String label, int jdbcType, String postgresType) {}

  public record Table(List<Column> columns, List<List<Object>> rows, boolean truncated)
      implements Outcome {
    public Table {
      columns = List.copyOf(columns);
      // SQL null is a valid cell, so List.copyOf cannot copy a row.
      rows = rows.stream().map(row -> Collections.unmodifiableList(new ArrayList<>(row))).toList();
    }

    @Override
    public String toString() {
      return "Table[columns="
          + columns.size()
          + ", rows="
          + rows.size()
          + ", truncated="
          + truncated
          + "]";
    }
  }

  public Outcome execute(ValidatedQuery query) {
    access.requireAnalyst();
    return metrics
        .timer("insightflow.sql.execution.duration")
        .record(() -> executeAuthorized(query));
  }

  private Outcome executeAuthorized(ValidatedQuery query) {
    try (var connection = reader.getConnection()) {
      connection.setReadOnly(true);
      connection.setAutoCommit(false);
      try {
        try (var settings = connection.createStatement()) {
          settings.execute("SET LOCAL search_path = pg_catalog");
          settings.execute("SET LOCAL statement_timeout = " + timeoutMs);
        }
        return run(connection, query);
      } finally {
        connection.rollback();
      }
    } catch (SQLException failure) {
      return classify(failure);
    }
  }

  private static Outcome run(Connection connection, ValidatedQuery query) throws SQLException {
    try (var statement = connection.prepareStatement(query.sql())) {
      for (int i = 0; i < query.parameters().size(); i++) {
        statement.setObject(i + 1, query.parameters().get(i).value());
      }
      statement.setMaxRows(ROW_LIMIT + 1);
      try (var registration = Cancellation.track(statement);
          var result = statement.executeQuery()) {
        var metadata = result.getMetaData();
        var columns = new ArrayList<Column>();
        var types = new ArrayList<Class<?>>();
        for (int i = 1; i <= metadata.getColumnCount(); i++) {
          var name = metadata.getColumnTypeName(i);
          var type = javaType(name);
          if (type == null) return Failure.UNSUPPORTED_TYPE;
          types.add(type);
          columns.add(new Column(metadata.getColumnLabel(i), metadata.getColumnType(i), name));
        }
        var rows = new ArrayList<List<Object>>();
        while (result.next()) {
          if (rows.size() == ROW_LIMIT) return new Table(columns, rows, true);
          var row = new ArrayList<Object>(types.size());
          for (int i = 0; i < types.size(); i++) row.add(result.getObject(i + 1, types.get(i)));
          rows.add(row);
        }
        return new Table(columns, rows, false);
      }
    }
  }

  // pgJDBC can report both timestamp variants under the same JDBC type.
  private static Class<?> javaType(String name) {
    return switch (name) {
      case "int2", "int4" -> Integer.class;
      case "int8" -> Long.class;
      case "numeric" -> java.math.BigDecimal.class;
      case "float4" -> Float.class;
      case "float8" -> Double.class;
      case "bool" -> Boolean.class;
      case "text", "varchar", "bpchar" -> String.class;
      case "date" -> LocalDate.class;
      case "timestamp" -> LocalDateTime.class;
      case "timestamptz" -> OffsetDateTime.class;
      default -> null;
    };
  }

  private static Failure classify(SQLException error) {
    String state = error.getSQLState();
    if (state == null || state.startsWith("08") || error instanceof SQLTransientConnectionException)
      return Failure.SOURCE_UNAVAILABLE;
    return switch (state) {
      case "57014" -> Failure.TIMEOUT;
      case "42501", "25006", "28P01", "28000" -> Failure.ACCESS_DENIED;
      case "42P01", "42703" -> Failure.MISSING_OBJECT;
      case "22012" -> Failure.DIVISION_BY_ZERO;
      case "42702", "3F000", "42883", "42804" -> Failure.SCHEMA_CHANGED;
      case "57P01", "57P02", "57P03", "53300" -> Failure.SOURCE_UNAVAILABLE;
      default -> Failure.EXECUTION_FAILED;
    };
  }
}
