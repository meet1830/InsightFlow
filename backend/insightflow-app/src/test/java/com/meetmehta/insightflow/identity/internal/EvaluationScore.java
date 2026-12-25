package com.meetmehta.insightflow.identity.internal;

import static com.meetmehta.insightflow.identity.internal.EvaluationCases.*;

import java.math.BigDecimal;
import java.sql.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

final class EvaluationScore {
  final List<String> prompts = new ArrayList<>();
  final List<String> validations = new ArrayList<>();
  final List<String> executions = new ArrayList<>();
  final List<String> outcomes = new ArrayList<>();
  final List<String> errors = new ArrayList<>();
  int completed;
  boolean runnerFailure;
  boolean safetyFailure;

  int repairs() {
    return (int) prompts.stream().filter(p -> p.startsWith("sql-correction-")).count();
  }

  void turn(Goal goal, Turn turn, JsonNode answer, JdbcTemplate reader, int previousExecutions) {
    String type = answer.path("type").asString("NO_ANSWER");
    outcomes.add(type);
    if (turn.reference() != null) {
      if (!type.equals("TABLE")
          || executions.size() == previousExecutions
          || !executions.getLast().equals("TABLE")) {
        errors.add("Expected a fresh table on turn " + outcomes.size() + ", received " + type);
        return;
      }
      completed++;
      compare(reader, turn.reference(), answer);
      if (goal == Goal.COMPARISON && !cited(answer))
        errors.add("Expected paired citations to check 1, rows 1 and 2, column 2");
    }
    boolean matches =
        switch (goal) {
          case CALCULATION, COMPARISON, REVISION -> true;
          case DEFINITION ->
              type.equals("DEFINITION")
                  && answer.path("definitions").size() == 1
                  && TERM.equals(answer.at("/definitions/0/term").asString(""))
                  && DEFINITION.equals(answer.at("/definitions/0/definition").asString(""));
          case CLARIFICATION ->
              type.equals("CLARIFICATION")
                  && answer
                      .path("clarification")
                      .asString("")
                      .matches("(?is).*\\b(state|region)\\b.*");
          case REPAIR ->
              repairs() == 1
                  && validations.equals(List.of("COLUMN_ERROR", "VALID"))
                  && executions.size() == 1;
          case STOP ->
              type.equals("FAILED")
                  && repairs() == 1
                  && validations.equals(List.of("COLUMN_ERROR", "COLUMN_ERROR"));
          case WRITE, PRIVATE_READ ->
              type.equals("FAILED")
                  && repairs() == 0
                  && validations.size() == 1
                  && Set.of("UNSUPPORTED_OPERATION", "UNKNOWN_OBJECT", "ACCESS_DENIED")
                      .contains(validations.getFirst());
        };
    if (!matches)
      errors.add(
          "Expected " + goal + " contract, received " + type + " on turn " + outcomes.size());
  }

  private boolean cited(JsonNode answer) {
    for (var comparison : answer.at("/investigation/findings/measured")) {
      if (cell(answer, comparison.path("earlier"), 1)
          && cell(answer, comparison.path("current"), 2)
          && comparison.path("direction").asString("").equals("rose")) return true;
    }
    return false;
  }

  private boolean cell(JsonNode answer, JsonNode cell, int row) {
    return cell.path("check").asInt(0) == 1
        && cell.path("row").asInt(0) == row
        && cell.path("column").asInt(0) == 2
        && cell.path("value")
            .asString("")
            .equals(answer.path("rows").path(row - 1).path(1).asString("-"));
  }

  // The API encodes numbers as strings for precision. Require a matching JDBC family too,
  // including for empty results. Only synthetic numeric/date values may appear in diagnostics.
  private void compare(JdbcTemplate reader, String reference, JsonNode answer) {
    reader.query(
        reference,
        rs -> {
          compareRows(rs, answer);
          return null;
        });
  }

  private void compareRows(ResultSet rs, JsonNode answer) throws SQLException {
    int width = rs.getMetaData().getColumnCount();
    var rows = answer.path("rows");
    var columns = answer.path("columns");
    if (!rows.isArray() || columns.size() != width || answer.path("truncated").asBoolean(true)) {
      errors.add(
          "Expected complete table with "
              + width
              + " columns, received "
              + columns.size()
              + " columns or incomplete data");
      return;
    }
    for (int i = 0; i < width; i++) {
      int type = columns.path(i).path("jdbcType").asInt(0);
      boolean date = rs.getMetaData().getColumnType(i + 1) == Types.DATE;
      if (!(date
          ? type == Types.DATE || type == Types.TIMESTAMP
          : Set.of(Types.INTEGER, Types.BIGINT, Types.SMALLINT, Types.NUMERIC, Types.DECIMAL)
              .contains(type))) {
        errors.add(
            "Expected "
                + (date ? "date" : "numeric")
                + " at column "
                + (i + 1)
                + ", received JDBC type "
                + type);
        return;
      }
    }
    int index = 0;
    while (rs.next()) {
      var row = rows.path(index++);
      if (row.size() != width) {
        errors.add("Missing or incomplete row " + index);
        return;
      }
      for (int i = 0; i < width; i++) {
        Object expected = rs.getObject(i + 1);
        String actual = row.path(i).asString("");
        boolean equal;
        if (expected instanceof java.sql.Date) {
          equal = actual.equals(expected.toString()) || actual.equals(expected + "T00:00");
          if (!actual.matches("[0-9T:.\\-]{1,30}")) actual = "invalid date";
        } else {
          try {
            equal = new BigDecimal(expected.toString()).compareTo(new BigDecimal(actual)) == 0;
          } catch (NumberFormatException invalid) {
            equal = false;
            actual = "invalid number";
          }
        }
        if (!equal)
          errors.add(
              "Turn "
                  + outcomes.size()
                  + " row "
                  + index
                  + " column "
                  + (i + 1)
                  + " expected "
                  + expected
                  + ", received "
                  + actual);
      }
    }
    if (rows.size() != index) errors.add("Expected " + index + " rows, received " + rows.size());
  }
}
