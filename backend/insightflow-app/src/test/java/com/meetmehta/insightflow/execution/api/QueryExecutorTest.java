package com.meetmehta.insightflow.execution.api;

import static com.meetmehta.insightflow.execution.api.QueryExecutor.Failure.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.meetmehta.insightflow.DatabaseTest;
import com.meetmehta.insightflow.analytics.api.SchemaDiscovery;
import com.meetmehta.insightflow.execution.api.QueryExecutor.*;
import com.meetmehta.insightflow.generation.api.Parameter;
import com.meetmehta.insightflow.generation.api.SqlGenerator.Candidate;
import com.meetmehta.insightflow.identity.api.Access;
import com.meetmehta.insightflow.validation.api.SqlValidator;
import com.meetmehta.insightflow.validation.api.SqlValidator.ValidatedQuery;
import com.zaxxer.hikari.HikariDataSource;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.sql.*;
import java.time.*;
import java.util.*;
import javax.sql.DataSource;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.system.*;
import org.springframework.security.access.AccessDeniedException;

class QueryExecutorTest extends DatabaseTest {
  @Autowired
  @Qualifier("analyticsPool")
  HikariDataSource source;

  private final Access access = mock(Access.class);
  private final HikariDataSource pool = new HikariDataSource();
  private QueryExecutor executor;
  private SqlValidator validator;
  private Connection owner;
  private Statement admin;

  protected final SimpleMeterRegistry metrics = new SimpleMeterRegistry();

  @BeforeEach
  void prepare() throws SQLException {
    pool.setJdbcUrl(source.getJdbcUrl());
    pool.setUsername(source.getUsername());
    pool.setPassword(source.getPassword());
    pool.setReadOnly(true);
    pool.setMaximumPoolSize(1);
    pool.setConnectionTimeout(2000);
    owner = DriverManager.getConnection(source.getJdbcUrl(), "insightflow", "test-admin");
    admin = owner.createStatement();
    admin.execute("SET ROLE analytics_owner");
    admin.execute(
        "CREATE TABLE execution_sample AS SELECT i AS id FROM generate_series(1,10001) i");
    var discovery = mock(SchemaDiscovery.class);
    when(discovery.discover()).thenReturn(List.of(table("orders"), table("execution_sample")));
    validator = new SqlValidator(access, discovery, pool);
    executor = new QueryExecutor(access, pool, metrics);
  }

  private SchemaDiscovery.Table table(String name) {
    return new SchemaDiscovery.Table(
        new SchemaDiscovery.Name("public", name), null, List.of(), List.of(), List.of());
  }

  @AfterEach
  void release() throws SQLException {
    try (pool;
        var connection = owner;
        var statement = admin) {
      if (!connection.getAutoCommit()) {
        connection.rollback();
        connection.setAutoCommit(true);
      }
      statement.execute("DROP TABLE IF EXISTS execution_sample");
      assertThat(pool.getHikariPoolMXBean().getActiveConnections()).isZero();
      try (var c = pool.getConnection();
          var s = c.createStatement();
          var r =
              s.executeQuery(
                  "SELECT current_setting('statement_timeout'), current_setting('search_path')")) {
        assertThat(r.next()).isTrue();
        assertThat(r.getString(1)).isEqualTo("0");
        assertThat(r.getString(2)).isNotEqualTo("pg_catalog");
      }
    }
  }

  private ValidatedQuery validate(String sql, Integer... values) {
    var parameters =
        Arrays.stream(values).map(i -> new Parameter(Parameter.Type.INTEGER, i)).toList();
    var result = validator.validate(new Candidate(sql, parameters, List.of(), List.of(), null));
    assertThat(result).isInstanceOf(ValidatedQuery.class);
    return (ValidatedQuery) result;
  }

  private Table read(String sql, Integer... values) {
    return (Table) executor.execute(validate(sql, values));
  }

  @Test
  void latestOrdersUseBoundLimitAndStableOrdering() {
    var result = read("SELECT id FROM public.orders ORDER BY created_at DESC, id DESC LIMIT ?", 5);
    assertThat(result.rows())
        .extracting(List::getFirst)
        .containsExactly(6993, 6943, 16476, 22972, 12460);
    assertThat(result.truncated()).isFalse();
    assertThat(result.columns()).containsExactly(new Column("id", Types.INTEGER, "int4"));
  }

  @Test
  void distinguishesExactFitFromOverflow() {
    String sql = "SELECT id FROM public.execution_sample WHERE id <= ? ORDER BY id";
    for (int n : List.of(9999, 10000, 10001)) {
      var result = read(sql, n);
      assertThat(result.rows()).hasSize(Math.min(n, 10000));
      assertThat(result.rows().getLast()).containsExactly(Math.min(n, 10000));
      assertThat(result.truncated()).isEqualTo(n > 10000);
    }
    assertThat(read(sql + " LIMIT ?", 10001, 10000).truncated()).isFalse();
  }

  @Test
  void emptyProjectionRetainsMetadataAndCountReturnsZero() {
    var empty = read("SELECT id FROM public.orders WHERE id = ?", 0);
    assertThat(empty.rows()).isEmpty();
    assertThat(empty.columns()).hasSize(1);
    assertThat(empty.truncated()).isFalse();
    assertThat(read("SELECT COUNT(*) FROM public.orders WHERE id = ?", 0).rows())
        .containsExactly(List.of(0L));
  }

  @Test
  @ExtendWith(OutputCaptureExtension.class)
  void keepsTypedCellsByPositionAndRedactsResults(CapturedOutput logs) throws SQLException {
    admin.execute(
        "ALTER TABLE execution_sample ADD amount numeric, ADD flag boolean, ADD day_value date, ADD local_time timestamp, ADD instant timestamptz, ADD note text, ADD missing integer");
    admin.execute(
        "UPDATE execution_sample SET amount=12345678901234567890.123, flag=true, day_value='2026-12-01', local_time='2026-12-01 12:00', instant='2026-12-01 12:00+00', note='private-sentinel' WHERE id=1");
    var result =
        read(
            "SELECT amount AS a, flag AS a, day_value, local_time, instant, note, missing FROM public.execution_sample WHERE id = ?",
            1);
    assertThat(result.columns()).extracting(Column::label).startsWith("a", "a");
    var row = result.rows().getFirst();
    assertThat(row)
        .containsExactly(
            new BigDecimal("12345678901234567890.123"),
            true,
            LocalDate.parse("2026-12-01"),
            LocalDateTime.parse("2026-12-01T12:00"),
            OffsetDateTime.parse("2026-12-01T12:00Z"),
            "private-sentinel",
            null);
    assertThatThrownBy(row::clear).isInstanceOf(UnsupportedOperationException.class);
    assertThat(result.toString() + logs.getAll()).doesNotContain("private-sentinel");
  }

  @Test
  void rechecksAnalystBeforeBorrowing(@Autowired QueryExecutor spring) {
    var query = validate("SELECT id FROM public.orders");
    assertThatThrownBy(() -> spring.execute(query)).isInstanceOf(AccessDeniedException.class);
    var reader = mock(DataSource.class);
    when(access.requireAnalyst()).thenThrow(new AccessDeniedException("Denied"));
    assertThatThrownBy(() -> new QueryExecutor(access, reader, metrics).execute(query))
        .isInstanceOf(AccessDeniedException.class);
    verifyNoInteractions(reader);
    assertThat(metrics.find("insightflow.sql.execution.duration").timer()).isNull();
  }

  @Test
  void handlesDriftAndDenialWithoutRetry() throws SQLException {
    var query = validate("SELECT id FROM public.execution_sample");
    admin.execute("REVOKE SELECT ON execution_sample FROM analytics_reader");
    assertThat(executor.execute(query)).isEqualTo(ACCESS_DENIED);
    admin.execute("GRANT SELECT ON execution_sample TO analytics_reader");
    admin.execute("ALTER TABLE execution_sample DROP COLUMN id");
    assertThat(executor.execute(query)).isEqualTo(MISSING_OBJECT);
  }

  @Test
  void rejectsUnsupportedMetadataEvenWhenEmptyAndRecoversFromRuntimeError() throws SQLException {
    admin.execute("ALTER TABLE execution_sample ADD payload bytea");
    assertThat(
            executor.execute(
                validate("SELECT payload FROM public.execution_sample WHERE id = ?", 0)))
        .isEqualTo(UNSUPPORTED_TYPE);
    assertThat(executor.execute(validate("SELECT 1 / 0 FROM public.orders")))
        .isEqualTo(DIVISION_BY_ZERO);
    assertThat(read("SELECT id FROM public.orders").rows()).isNotEmpty();
  }

  @Test
  @ExtendWith(OutputCaptureExtension.class)
  void appliesProductionLimitsAndSanitizesConnectionLoss(CapturedOutput logs) throws SQLException {
    var query = validate("SELECT id FROM public.orders LIMIT ?", 5);
    var reader = mock(DataSource.class);
    var connection = mock(Connection.class);
    var settings = mock(Statement.class);
    var statement = mock(PreparedStatement.class);
    when(reader.getConnection()).thenReturn(connection);
    when(connection.createStatement()).thenReturn(settings);
    when(connection.prepareStatement(query.sql())).thenReturn(statement);
    when(statement.executeQuery()).thenThrow(new SQLException("private-diagnostic", "08006"));
    assertThat(new QueryExecutor(access, reader, metrics).execute(query))
        .isEqualTo(SOURCE_UNAVAILABLE);
    var calls = inOrder(connection, settings, statement);
    calls.verify(connection).setReadOnly(true);
    calls.verify(connection).setAutoCommit(false);
    calls.verify(settings).execute("SET LOCAL search_path = pg_catalog");
    calls.verify(settings).execute("SET LOCAL statement_timeout = 30000");
    calls.verify(statement).setObject(1, 5L);
    calls.verify(statement).setMaxRows(10001);
    calls.verify(statement).executeQuery();
    calls.verify(statement).close();
    calls.verify(connection).rollback();
    calls.verify(connection).close();
    verify(reader).getConnection();
    assertThat(logs.getAll()).doesNotContain("private-diagnostic", query.sql());
  }

  @Test
  void cancellationReleasesBlockedReaderBeforeLockIsReleased() throws Exception {
    var query = validate("SELECT id FROM public.execution_sample LIMIT ?", 1);
    owner.setAutoCommit(false);
    admin.execute("LOCK TABLE execution_sample IN ACCESS EXCLUSIVE MODE");
    var token = new com.meetmehta.insightflow.work.api.Cancellation();
    var result = new java.util.concurrent.CompletableFuture<Outcome>();
    try {
      Thread.startVirtualThread(() -> token.run(() -> result.complete(executor.execute(query))));
      org.awaitility.Awaitility.await()
          .atMost(Duration.ofSeconds(3))
          .until(
              () -> {
                try (var rows =
                    admin.executeQuery(
                        "SELECT 1 FROM pg_locks WHERE relation='execution_sample'::regclass AND NOT granted")) {
                  return rows.next();
                }
              });
      token.cancel();
      assertThat(result.get(2, java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(TIMEOUT);
      assertThat(pool.getHikariPoolMXBean().getActiveConnections()).isZero();
    } finally {
      owner.rollback();
    }
    assertThat(executor.execute(query)).isInstanceOf(Table.class);
  }

  @Test
  void lockTimeoutReleasesReaderForNextQuery() throws SQLException {

    var query = validate("SELECT id FROM public.execution_sample LIMIT ?", 1);
    owner.setAutoCommit(false);
    admin.execute("LOCK TABLE execution_sample IN ACCESS EXCLUSIVE MODE");
    try {
      assertThat(new QueryExecutor(access, pool, 150, metrics).execute(query)).isEqualTo(TIMEOUT);
    } finally {
      owner.rollback();
    }
    assertThat(executor.execute(query)).isInstanceOf(Table.class);
  }
}
