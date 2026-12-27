package com.meetmehta.insightflow.validation;

import static com.meetmehta.insightflow.generation.api.Parameter.Type.*;
import static com.meetmehta.insightflow.validation.api.SqlValidator.Rejection.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.meetmehta.insightflow.DatabaseTest;
import com.meetmehta.insightflow.analytics.api.SchemaDiscovery;
import com.meetmehta.insightflow.analytics.api.SchemaDiscovery.*;
import com.meetmehta.insightflow.generation.api.Parameter;
import com.meetmehta.insightflow.generation.api.SqlGenerator.Candidate;
import com.meetmehta.insightflow.identity.api.Access;
import com.meetmehta.insightflow.validation.api.SqlValidator;
import com.meetmehta.insightflow.validation.api.SqlValidator.*;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.*;
import java.util.*;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.security.access.AccessDeniedException;

class SqlValidatorTest extends DatabaseTest {
  @Autowired
  @Qualifier("analyticsPool")
  HikariDataSource pool;

  private final Access access = mock(Access.class);
  private final SchemaDiscovery discovery = mock(SchemaDiscovery.class);
  private SqlValidator validator;
  private final Parameter five = new Parameter(INTEGER, 5);
  private final Parameter status = new Parameter(TEXT, "sentinel");
  private final Parameter instant = new Parameter(TIMESTAMP, "2026-11-01T00:00:00+05:30");

  @BeforeEach
  void catalog() {
    validator = new SqlValidator(access, discovery, pool);
    when(discovery.discover())
        .thenReturn(
            Stream.of("orders", "regions", "payments", "customers", "order_items")
                .map(
                    name ->
                        new Table(new Name("public", name), null, List.of(), List.of(), List.of()))
                .toList());
  }

  @AfterEach
  void releasesConnection() {
    assertThat(pool.getHikariPoolMXBean().getActiveConnections()).isZero();
  }

  private Outcome validate(String sql, Parameter... params) {
    return validator.validate(new Candidate(sql, List.of(params), List.of(), List.of(), null));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "SELECT r.state, COUNT(*) AS total FROM public.orders o JOIN public.regions r ON o.region_id=r.id GROUP BY r.state ORDER BY total DESC",
        "WITH totals AS (SELECT region_id, COUNT(*) AS n FROM public.orders GROUP BY region_id) SELECT region_id, DENSE_RANK() OVER (ORDER BY n DESC) AS ranking FROM totals",
        "SELECT date_trunc('month',timezone('Asia/Kolkata',created_at)) AS month, count(*) FROM public.orders GROUP BY 1 ORDER BY 1",
        "SELECT date_trunc('month',created_at) AS month, count(*) FROM public.orders GROUP BY 1 ORDER BY month",
        "SELECT order_id, sum(units) FROM public.order_items GROUP BY order_id HAVING sum(units) > 0",
        "SELECT DATE_TRUNC('month', created_at) AS period, COUNT(*) FROM public.orders GROUP BY period ORDER BY period",
        "SELECT id FROM public.orders WHERE created_at >= CURRENT_DATE - INTERVAL '30 days'",
        "SELECT AVG(amount) OVER (ORDER BY id ROWS BETWEEN 6 PRECEDING AND CURRENT ROW) FROM public.payments",
        "SELECT PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY amount) FROM public.payments",
        "SELECT DISTINCT ON (customer_id) customer_id,id,created_at FROM public.orders ORDER BY customer_id,created_at DESC,id DESC",
        "SELECT customer_id FROM public.orders JOIN (SELECT id AS customer_id FROM public.customers) AS c USING (customer_id)",
        "SELECT CASE region_id WHEN 1 THEN 10 ELSE 0 END FROM public.orders",
        "SELECT CONCAT(status,id), SUBSTRING(status FROM 1 FOR 3) FROM public.orders",
        "SELECT status,region_id,COUNT(*) FROM public.orders GROUP BY GROUPING SETS ((status),(region_id),())",
        "SELECT status,region_id,COUNT(*) FROM public.orders GROUP BY ROLLUP(status,region_id)",
        "SELECT status,region_id,COUNT(*) FROM public.orders GROUP BY CUBE(status,region_id)",
        "SELECT 1 / 0 FROM public.orders",
        "SELECT DISTINCT o.id FROM public.orders AS o LEFT JOIN public.payments p ON p.order_id=o.id WHERE p.id IS NULL",
        "SELECT id FROM public.orders UNION ALL SELECT id FROM public.regions ORDER BY id",
        "SELECT id FROM public.orders INTERSECT SELECT id FROM public.regions EXCEPT SELECT id FROM public.payments",
        "SELECT o.id FROM public.orders o WHERE EXISTS (SELECT 1 FROM public.payments p WHERE p.order_id=o.id)",
        "SELECT id FROM public.orders WHERE region_id IN (SELECT id FROM public.regions)",
        "SELECT COUNT(DISTINCT region_id), MAX(created_at) FROM public.orders",
        "SELECT DATE_TRUNC('month', created_at), EXTRACT(YEAR FROM created_at) FROM public.orders",
        "SELECT ROUND(SUM(amount)/NULLIF(COUNT(*),0),2) AS mean FROM public.payments",
        "SELECT id, SUM(amount) OVER (PARTITION BY order_id ORDER BY id) AS running FROM public.payments",
        "SELECT o.id FROM public.orders o CROSS JOIN public.regions r",
        "SELECT CAST(id AS numeric), id::text FROM public.orders",
        "SELECT UPPER(status), CASE WHEN status IS NULL THEN 0 ELSE 1 END AS flag FROM public.orders"
      })
  void acceptsAnalyticalReads(String sql) {
    assertThat(validate(sql)).as(sql).isInstanceOf(ValidatedQuery.class);
  }

  @Test
  void preservesOriginalPositionsAcrossScopes() {
    var result =
        validate(
            "SELECT COALESCE(t.status, ?) AS label FROM (SELECT status FROM public.orders WHERE created_at>=? AND id>?) t LIMIT ? OFFSET ?",
            status,
            instant,
            five,
            five,
            five);
    assertThat(result)
        .isInstanceOfSatisfying(
            ValidatedQuery.class,
            q -> {
              assertThat(q.parameters()).containsExactly(status, instant, five, five, five);
              assertThat(q.sql()).contains("public.orders").doesNotContain("sentinel");
              assertThat(q.toString()).doesNotContain("sentinel", "SELECT");
              assertThatThrownBy(() -> q.parameters().clear())
                  .isInstanceOf(UnsupportedOperationException.class);
            });
  }

  @Test
  void checksFiltersHavingAndWindowOrder() {
    assertThat(
            validate(
                "SELECT status, COUNT(*) FROM public.orders WHERE (status IN (?,?) OR NOT status LIKE ?) AND id BETWEEN ? AND ? GROUP BY status HAVING COUNT(*) > ? ORDER BY COUNT(*) DESC",
                status,
                status,
                status,
                five,
                five,
                five))
        .isInstanceOf(ValidatedQuery.class);
    assertThat(validate("SELECT id FROM public.orders WHERE created_at>=? AND id>?", five, instant))
        .isEqualTo(PARAMETER_MISMATCH);
    assertThat(validate("SELECT id FROM public.orders WHERE id=?", status))
        .isEqualTo(PARAMETER_MISMATCH);
    assertThat(validate("SELECT id FROM public.orders WHERE id=?")).isEqualTo(PARAMETER_MISMATCH);
    assertThat(validate("SELECT id FROM public.orders", five)).isEqualTo(PARAMETER_MISMATCH);
    for (var bad : List.of(status, new Parameter(INTEGER, 0), new Parameter(INTEGER, -1)))
      assertThat(validate("SELECT id FROM public.orders LIMIT ?", bad))
          .isEqualTo(PARAMETER_MISMATCH);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "SELECT id FROM public.orders WHERE id=(3)",
        "SELECT id FROM public.orders WHERE id=CAST(3 AS integer)",
        "SELECT id FROM public.orders WHERE id IN (SELECT id FROM pg_catalog.pg_class)",
        "SELECT SUM(amount) OVER (ORDER BY id ROWS BETWEEN pg_sleep(1) PRECEDING AND CURRENT ROW) FROM public.payments",
        "SELECT DISTINCT ON (pg_sleep(1)) id FROM public.orders",
        "SELECT COUNT(*) FROM public.orders GROUP BY GROUPING SETS ((pg_sleep(1)),())",
        "SELECT substring(status FROM pg_sleep(1) FOR 2) FROM public.orders",
        "SELECT id FROM public.orders GROUP BY id HAVING pg_sleep(1) IS NULL",
        "SELECT id FROM public.orders WHERE id=? FOR UPDATE",
        "SELECT id FROM public.orders WHERE id IN (1,2)",
        "SELECT id FROM public.orders ORDER BY id USING >",
        "SELECT count(*) FILTER (WHERE pg_sleep(1) IS NULL) FROM public.orders",
        "SELECT tableoid FROM public.orders",
        "SELECT o.ctid FROM public.orders o",
        "SELECT count(*) OVER (PARTITION BY pg_sleep(1)) FROM public.orders",
        "SELECT id FROM public.orders WHERE status=pg_catalog.lower(?)",
        "SELECT id FROM public.orders ORDER BY pg_catalog.pg_sleep(1)",
        "DELETE FROM public.orders",
        "SELECT id FROM public.orders; UPDATE public.orders SET id=1",
        "WITH x AS (DELETE FROM public.orders RETURNING id) SELECT id FROM x",
        "WITH RECURSIVE x AS (SELECT id FROM public.orders) SELECT id FROM x",
        "SELECT count(*) FROM public.orders HAVING sum(pg_sleep(1)) > 0",
        "SELECT id FROM public.orders WHERE id > 0",
        "SELECT to_char(pg_sleep(1),'YYYY-MM') FROM public.orders",
        "SELECT to_char(created_at,'unsupported') FROM public.orders",
        "SELECT created_at AT TIME ZONE pg_sleep(1) FROM public.orders",
        "SELECT pg_sleep(1) AT TIME ZONE 'Asia/Kolkata' FROM public.orders",
        "SELECT created_at AT TIME ZONE 'Not/AZone' FROM public.orders",
        "SELECT timezone('Not/AZone',created_at) FROM public.orders",
        "SELECT timezone('Asia/Kolkata',pg_sleep(1)) FROM public.orders",
        "SELECT id FROM public.orders WHERE status='Asia/Kolkata'",
        "SELECT timezone(pg_sleep(1), created_at) FROM public.orders",
        "SELECT pg_sleep(5) FROM public.orders",
        "SELECT public.sum(id) FROM public.orders",
        "SELECT id INTO shadow FROM public.orders",
        "SELECT id FROM public.orders FOR UPDATE",
        "SELECT id FROM public.orders FOR SHARE",
        "SELECT * FROM public.orders",
        "SELECT id FROM public.orders ORDER BY pg_advisory_lock(id)",
        "SELECT rank() OVER (ORDER BY pg_sleep(1)) FROM public.orders",
        "SELECT id FROM public.orders UNION SELECT pg_sleep(1)",
        "SELECT id FROM public.orders WHERE id IN (SELECT pg_sleep(5))",
        "SELECT id FROM public.orders WHERE status='?'",
        "SELECT id FROM public.orders WHERE id=3",
        "SELECT id FROM public.orders LIMIT 5",
        "SELECT id FROM public.orders -- comment",
        "SELECT id FROM public.orders WHERE",
        "SELECT FROM",
        "SELECT id FROM pg_catalog.pg_class",
        "SELECT id FROM public.orders WHERE id=?1",
        "SELECT status::regclass FROM public.orders",
        "SELECT id FROM public.orders FETCH FIRST 1 ROW ONLY"
      })
  void rejectsUntrustedStatements(String sql) {
    var guarded = mock(DataSource.class);
    validator = new SqlValidator(access, discovery, guarded);
    assertThat(validate(sql)).as(sql).isInstanceOf(Rejection.class);
    verifyNoInteractions(guarded);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "SELECT id FROM public.orders o JOIN public.regions r ON o.region_id=r.id",
        "SELECT o.id FROM public.orders o JOIN public.regions r ON o.missing=r.id",
        "SELECT SalesChannel FROM public.orders",
        "SELECT id FROM public.orders WHERE missing IS NULL",
        "SELECT id FROM public.orders ORDER BY missing",
        "WITH x AS (SELECT status FROM public.orders) SELECT id FROM x"
      })
  void distinguishesColumnErrors(String sql) {
    assertThat(validate(sql)).isEqualTo(COLUMN_ERROR);
  }

  @ParameterizedTest
  @ValueSource(strings = {"SELECT id FROM orders", "SELECT id FROM public.missing"})
  void rejectsUnresolvedReferences(String sql) {
    assertThat(validate(sql)).isEqualTo(UNKNOWN_OBJECT);
  }

  @Test
  @ExtendWith(OutputCaptureExtension.class)
  void rejectsMalformedSqlWithoutEchoingInput(CapturedOutput logs) {
    var invalid = validate("SELECT sentinel_private FROM public.orders WHERE id =");
    assertThat(invalid).isEqualTo(INVALID_SYNTAX);
    assertThat(logs.getAll())
        .contains("stage=parse reason=INVALID_SYNTAX")
        .doesNotContain("sentinel_private");
    assertThat(validate("SELECT ? FROM public.orders", status)).isEqualTo(PARAMETER_MISMATCH);
  }

  @Test
  @ExtendWith(OutputCaptureExtension.class)
  void diagnosesUnboundStatusAndThresholdWithoutLoggingTheirValues(CapturedOutput logs) {
    String sql =
        """
        WITH eligible AS (SELECT id FROM public."orders" WHERE status = ?)
        SELECT count(*) AS total FROM eligible HAVING count(*) > ?
        """;
    var zero = new Parameter(INTEGER, 0);
    assertThat(validate(sql.replace("status = ?", "status = 'private_status'"), zero))
        .isEqualTo(UNSUPPORTED_OPERATION);
    assertThat(validate(sql.replace("> ?", "> 5"), status)).isEqualTo(PARAMETER_MISMATCH);
    assertThat(validate(sql, status, zero)).isInstanceOf(ValidatedQuery.class);
    assertThat(logs.getAll())
        .contains(
            "stage=policy reason=UNSUPPORTED_OPERATION", "stage=policy reason=PARAMETER_MISMATCH")
        .doesNotContain("private_status", "sentinel", "WITH eligible");
  }

  @Test
  void bindsIntegerRangesBetweenExistingParametersWithoutChangingQuotedNames() {
    var query =
        (ValidatedQuery)
            validate(
                """
      SELECT id AS "between 7 and 9" FROM public.orders WHERE status=? AND
      extract(month FROM created_at AT TIME ZONE 'Asia/Kolkata') BETWEEN 6 AND 11
      AND id BETWEEN ? AND 15 LIMIT ?
      """,
                status,
                five,
                five);
    assertThat(query.sql()).contains("between 7 and 9", "BETWEEN ? AND ?");
    assertThat(query.parameters())
        .extracting(Parameter::value)
        .containsExactly("sentinel", 6L, 11L, 5L, 15L, 5L);
    assertThat(validate("SELECT id FROM public.orders WHERE id BETWEEN 1 AND 3 AND status=?"))
        .isEqualTo(PARAMETER_MISMATCH);
    assertThat(validate("SELECT id FROM public.orders WHERE id BETWEEN 1 AND pg_sleep(1)"))
        .isInstanceOf(Rejection.class);
  }

  @Test
  void validatesLocalCalendarGroupingWithBoundZoneAndMonthRange() {
    var zone = new Parameter(TEXT, "Asia/Kolkata");
    assertThat(
            validate(
                "SELECT date_trunc('month', created_at AT TIME ZONE ?) AS period FROM public.orders WHERE extract(month FROM (created_at AT TIME ZONE ?)) BETWEEN ? AND ? GROUP BY 1",
                zone,
                zone,
                new Parameter(INTEGER, 6),
                new Parameter(INTEGER, 11)))
        .isInstanceOf(ValidatedQuery.class);
    assertThat(validate("SELECT created_at AT TIME ZONE 'Asia/Kolkata' FROM public.orders"))
        .isInstanceOf(ValidatedQuery.class);
  }

  @Test
  void validatesBoundFilterAndReplace() {
    assertThat(validate("SELECT COUNT(*) FILTER (WHERE status=?) FROM public.orders", status))
        .isInstanceOf(ValidatedQuery.class);
    assertThat(validate("SELECT REPLACE(status,?,?) FROM public.orders", status, status))
        .isInstanceOf(ValidatedQuery.class);
  }

  @Test
  void describesOnlyAndRollsBackOnPermissionFailure() throws SQLException {
    var reader = mock(DataSource.class);
    var connection = mock(Connection.class);
    var settings = mock(Statement.class);
    var description = mock(PreparedStatement.class);
    when(reader.getConnection()).thenReturn(connection);
    when(connection.createStatement()).thenReturn(settings);
    when(connection.prepareStatement(anyString())).thenReturn(description);
    when(description.getMetaData()).thenThrow(new SQLException("private database detail", "42501"));
    validator = new SqlValidator(access, discovery, reader);
    assertThat(validate("SELECT id FROM public.orders WHERE status=?", status))
        .isEqualTo(ACCESS_DENIED);
    var sequence = inOrder(connection, settings, description);
    sequence.verify(connection).setReadOnly(true);
    sequence.verify(connection).setAutoCommit(false);
    sequence.verify(settings).execute("SET LOCAL search_path = pg_catalog");
    sequence.verify(settings).execute("SET LOCAL statement_timeout = '3s'");
    sequence.verify(description).setObject(1, "sentinel");
    sequence.verify(description).getMetaData();
    sequence.verify(description).close();
    sequence.verify(connection).rollback();
    sequence.verify(connection).close();
    verifyNoMoreInteractions(description);
  }

  @Test
  void rejectsInvalidGroupingAndRecovers() {
    assertThat(validate("SELECT status,COUNT(*) FROM public.orders")).isEqualTo(GROUPING_ERROR);
    assertThat(validate("SELECT status FROM public.orders")).isInstanceOf(ValidatedQuery.class);
  }

  @Test
  void deniesBeforeParsingOrDiscovery() {
    when(access.requireAnalyst()).thenThrow(new AccessDeniedException("analyst required"));
    assertThatThrownBy(() -> validate("DELETE FROM public.orders"))
        .isInstanceOf(AccessDeniedException.class);
    verifyNoInteractions(discovery);
  }

  @Test
  void boundsParserInput() {
    assertThat(
            validate("SELECT " + "(".repeat(100) + "id" + ")".repeat(100) + " FROM public.orders"))
        .isEqualTo(UNSUPPORTED_OPERATION);
    assertThat(validate("SELECT " + "x".repeat(17000))).isEqualTo(UNSUPPORTED_OPERATION);
    verifyNoInteractions(discovery);
  }

  @Test
  void rechecksAccessAndMetadata() {
    String sql = "SELECT id FROM public.orders";
    assertThat(validate(sql)).as(sql).isInstanceOf(ValidatedQuery.class);
    when(discovery.discover()).thenReturn(List.of()).thenThrow(new SchemaDiscovery.Unavailable());
    assertThat(validate(sql)).isEqualTo(SCHEMA_UNAVAILABLE);
    assertThat(validate(sql)).isEqualTo(SCHEMA_UNAVAILABLE);
    when(access.requireAnalyst()).thenThrow(new AccessDeniedException("denied"));
    assertThatThrownBy(() -> validate(sql)).isInstanceOf(AccessDeniedException.class);
    verify(discovery, times(3)).discover();
  }
}
