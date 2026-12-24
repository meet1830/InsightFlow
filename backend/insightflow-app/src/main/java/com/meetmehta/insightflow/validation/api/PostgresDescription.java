package com.meetmehta.insightflow.validation.api;

import static com.meetmehta.insightflow.validation.api.SqlValidator.Rejection.*;

import com.meetmehta.insightflow.generation.api.Parameter;
import com.meetmehta.insightflow.validation.api.SqlValidator.Rejection;
import com.meetmehta.insightflow.work.api.Cancellation;
import java.sql.*;
import java.util.List;
import javax.sql.DataSource;

final class PostgresDescription {
  static void check(DataSource reader, String sql, List<Parameter> parameters) throws SQLException {
    try (var connection = reader.getConnection()) {
      connection.setReadOnly(true);
      connection.setAutoCommit(false);
      try {
        try (var settings = connection.createStatement()) {
          settings.execute("SET LOCAL search_path = pg_catalog");
          settings.execute("SET LOCAL statement_timeout = '3s'");
        }
        try (var statement = connection.prepareStatement(sql);
            var registration = Cancellation.track(statement)) {
          for (int i = 0; i < parameters.size(); i++) {
            statement.setObject(i + 1, parameters.get(i).value());
          }
          // pgJDBC describes an unexecuted statement using Parse/Describe, without Bind/Execute.
          SqlText.require(statement.getMetaData() != null);
        }
      } finally {
        connection.rollback();
      }
    }
  }

  static Rejection classify(String state) {
    if (state == null) return SCHEMA_UNAVAILABLE;
    return switch (state) {
      case "42501", "25006" -> ACCESS_DENIED;
      case "42703", "42702" -> COLUMN_ERROR;
      case "42803" -> GROUPING_ERROR;
      case "42804" -> TYPE_MISMATCH;
      case "42P01", "42P09", "42712", "3F000" -> UNKNOWN_OBJECT;
      case "42883", "42P18", "42P08", "07001", "22023" -> PARAMETER_MISMATCH;
      default ->
          state.startsWith("42") || state.startsWith("22") ? INVALID_SYNTAX : SCHEMA_UNAVAILABLE;
    };
  }
}
