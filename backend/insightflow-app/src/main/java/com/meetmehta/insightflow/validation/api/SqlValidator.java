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

    private ValidatedQuery(String sql, List<Parameter> parameters) {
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
    try {
      if (candidate.sql() == null || candidate.sql().isBlank()) return Rejection.INVALID_SYNTAX;
      String input = candidate.sql().strip();
      if (input.endsWith(";")) input = input.substring(0, input.length() - 1);
      var tokens = SqlText.tokens(input);
      if (!(CCJSqlParserUtil.parse(input, parser -> parser.withTimeOut(1500))
          instanceof Select select)) return Rejection.UNSUPPORTED_OPERATION;
      var tables = discovery.discover();
      if (tables.isEmpty()) return Rejection.SCHEMA_UNAVAILABLE;
      new QueryCheck(tables, candidate.parameters()).check(select);
      // Keep the parsed SQL intact. Reject dialect rewrites that lose or change tokens.
      String sql = select.toString();
      SqlText.require(tokens.equals(SqlText.tokens(sql)));
      PostgresDescription.check(reader, sql, candidate.parameters());
      return new ValidatedQuery(sql, candidate.parameters());
    } catch (SQLException failure) {
      return PostgresDescription.classify(failure.getSQLState());
    } catch (SchemaDiscovery.Unavailable unavailable) {
      return Rejection.SCHEMA_UNAVAILABLE;
    } catch (SqlText.Denied denied) {
      return denied.reason;
    } catch (JSQLParserException | NumberFormatException invalid) {
      return Rejection.INVALID_SYNTAX;
    }
  }
}
