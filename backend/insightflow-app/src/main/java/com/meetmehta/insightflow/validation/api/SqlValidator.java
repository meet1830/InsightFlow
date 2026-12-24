package com.meetmehta.insightflow.validation.api;

import com.meetmehta.insightflow.analytics.api.SchemaDiscovery;
import com.meetmehta.insightflow.generation.api.Parameter;
import com.meetmehta.insightflow.generation.api.SqlGenerator.Candidate;
import com.meetmehta.insightflow.identity.api.Access;
import java.sql.SQLException;
import java.util.List;
import javax.sql.DataSource;
import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.statement.select.Select;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

@Service
public final class SqlValidator {
  private final Access access;
  private final SchemaDiscovery discovery;
  private final DataSource reader;

  public SqlValidator(
      Access access, SchemaDiscovery discovery, @Qualifier("analyticsPool") DataSource reader) {
    this.access = access;
    this.discovery = discovery;
    this.reader = reader;
  }

  public sealed interface Outcome permits ValidatedQuery, Rejection {}

  public enum Rejection implements Outcome {
    JOIN_ERROR,
    COLUMN_ERROR,
    GROUPING_ERROR,
    TYPE_MISMATCH,
    INVALID_SYNTAX,
    UNSUPPORTED_OPERATION,
    UNKNOWN_OBJECT,
    PARAMETER_MISMATCH,
    ACCESS_DENIED,
    SCHEMA_UNAVAILABLE
  }

  /**
   * Only the validator can create this immutable handoff. Keep SQL and values out of toString().
   */
  public static final class ValidatedQuery implements Outcome {
    private final String sql;
    private final List<Parameter> parameters;

    private final boolean aggregate;

    public boolean aggregate() {
      return aggregate;
    }

    private ValidatedQuery(String sql, List<Parameter> parameters, boolean aggregate) {
      this.aggregate = aggregate;
      this.sql = sql;
      this.parameters = List.copyOf(parameters);
    }

    public String sql() {
      return sql;
    }

    public List<Parameter> parameters() {
      return parameters;
    }
  }

  public Outcome validate(Candidate candidate) {
    access.requireAnalyst();
    String stage = "parse";
    try {
      if (candidate.sql() == null || candidate.sql().isBlank())
        return reject(stage, Rejection.INVALID_SYNTAX);
      String input = candidate.sql().strip();
      if (input.endsWith(";")) input = input.substring(0, input.length() - 1);
      var bound = SqlText.bindRanges(input, candidate.parameters());
      input = bound.sql();
      var tokens = SqlText.tokens(input);
      if (!(CCJSqlParserUtil.parse(input, parser -> parser.withTimeOut(1500))
          instanceof Select select)) return reject(stage, Rejection.UNSUPPORTED_OPERATION);
      stage = "catalog";
      var tables = discovery.discover();
      if (tables.isEmpty()) return reject(stage, Rejection.SCHEMA_UNAVAILABLE);
      stage = "policy";
      new QueryCheck(tables, bound.parameters()).check(select);
      // Keep the parsed SQL intact. Reject dialect rewrites that lose or change tokens.
      stage = "roundtrip";
      String sql = select.toString();
      SqlText.require(tokens.equals(SqlText.tokens(sql)));
      stage = "describe";
      PostgresDescription.check(reader, sql, bound.parameters());
      if (candidate.check() != null && !MeasureJoins.preservesRows(select, tables))
        return reject("measure-join", Rejection.JOIN_ERROR);
      return new ValidatedQuery(
          sql, bound.parameters(), QueryCheck.summaryProjection(select, tables));
    } catch (SQLException failure) {
      return reject(stage, PostgresDescription.classify(failure.getSQLState()));
    } catch (SchemaDiscovery.Unavailable unavailable) {
      return reject(stage, Rejection.SCHEMA_UNAVAILABLE);
    } catch (SqlText.Denied denied) {
      return reject(stage, denied.reason);
    } catch (JSQLParserException | NumberFormatException invalid) {
      return reject(stage, Rejection.INVALID_SYNTAX);
    }
  }

  private static Rejection reject(String stage, Rejection reason) {
    // The request ID is already in MDC. SQL, bindings and parser errors can contain private data.
    LoggerFactory.getLogger(SqlValidator.class)
        .info("SQL validation rejected stage={} reason={}", stage, reason);
    return reason;
  }
}
