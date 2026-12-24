package com.meetmehta.insightflow.workspace.internal;

import com.meetmehta.insightflow.execution.api.QueryExecutor.Column;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

final class ChartAnalyzer {
  private ChartAnalyzer() {}

  enum Type {
    LINE,
    BAR
  }

  // First type is the default. Positions refer to the original snapshot, including any ID.
  record Chart(int dimension, int measure, List<Type> types, boolean reverseLine) {}

  private static final Set<String> NUMBERS =
      Set.of("int2", "int4", "int8", "float4", "float8", "numeric");
  private static final Set<String> TEXT = Set.of("text", "varchar", "bpchar");
  private static final Set<String> TIME = Set.of("date", "timestamp", "timestamptz");
  private static final int MAX_BARS = 30;
  private static final int MAX_POINTS = 366;

  static Chart analyze(List<Column> columns, List<List<String>> rows, boolean truncated) {
    if (truncated || rows.size() < 2 || rows.size() > MAX_POINTS || columns.size() > 3) return null;
    int dimension = -1, measure = -1;
    var labels = new HashSet<String>();
    for (int i = 0; i < columns.size(); i++) {
      var column = columns.get(i);
      String name = column.label().strip().toLowerCase(Locale.ROOT);
      String type = column.postgresType();
      if (name.isEmpty() || name.length() > 100 || !labels.add(name)) return null;
      if (name.matches("(.*[ _])?(id|uuid|key|code)")) continue;
      if (TEXT.contains(type) || TIME.contains(type) || (NUMBERS.contains(type) && year(name))) {
        if (dimension >= 0) return null;
        dimension = i;
      } else if (NUMBERS.contains(type)) {
        if (measure >= 0) return null;
        measure = i;
      } else return null;
    }
    if (dimension < 0 || measure < 0) return null;
    // A third identifier can disambiguate a named ranking, but ID + time + amount
    // typically describes individual events rather than a series of period totals.
    if (columns.size() == 3 && !TEXT.contains(columns.get(dimension).postgresType())) return null;

    var categories = new HashSet<String>();
    var times = new ArrayList<LocalDateTime>();
    try {
      for (var row : rows) {
        String label = row.get(dimension);
        String value = row.get(measure);
        if (label == null
            || label.isBlank()
            || label.length() > 100
            || !categories.add(label.strip())
            || value == null
            || !plottable(value)) return null;
        var time = timeOf(columns.get(dimension), label);
        if (time != null) times.add(time);
      }

      if (columns.size() == 3 && !times.isEmpty()) return null;
      boolean bars = rows.size() <= MAX_BARS;
      if (times.size() == rows.size()) {
        boolean descending = times.getFirst().isAfter(times.getLast());
        if (regular(descending ? times.reversed() : times)) {
          return new Chart(
              dimension,
              measure,
              bars ? List.of(Type.LINE, Type.BAR) : List.of(Type.LINE),
              descending);
        }
      }
      return bars ? new Chart(dimension, measure, List.of(Type.BAR), false) : null;
    } catch (DateTimeException | NumberFormatException invalid) {
      return null;
    }
  }

  private static boolean plottable(String text) {
    if (text.length() > 64) return false;
    var exact = new BigDecimal(text);
    double value = exact.doubleValue();
    return Math.abs(value) <= 9007199254740991L && BigDecimal.valueOf(value).compareTo(exact) == 0;
  }

  private static boolean year(String name) {
    return name.matches("(.*[ _])?year");
  }

  private static LocalDateTime timeOf(Column column, String value) {
    return switch (column.postgresType()) {
      case "date" -> LocalDate.parse(value).atStartOfDay();
      case "timestamp" -> LocalDateTime.parse(value);
      case "timestamptz" ->
          OffsetDateTime.parse(value).withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
      default -> {
        if (year(column.label().strip().toLowerCase(Locale.ROOT)) && value.matches("[0-9]{4}"))
          yield Year.parse(value).atDay(1).atStartOfDay();
        if (value.matches("[0-9]{4}-[0-9]{2}"))
          yield YearMonth.parse(value).atDay(1).atStartOfDay();
        if (value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}"))
          yield LocalDate.parse(value).atStartOfDay();
        yield null;
      }
    };
  }

  // A category axis spaces points equally. Never bridge a detected gap or reorder ranked rows.
  private static boolean regular(List<LocalDateTime> times) {
    var first = times.getFirst();
    var step = Duration.between(first, times.get(1));
    if (step.isNegative() || step.isZero()) return false;
    boolean fixed = step.compareTo(Duration.ofDays(1)) <= 0 || step.equals(Duration.ofDays(7));
    boolean monthly = true, quarterly = true, annual = true;
    for (int i = 1; i < times.size(); i++) {
      var current = times.get(i);
      fixed &= Duration.between(times.get(i - 1), current).equals(step);
      monthly &= first.plusMonths(i).equals(current);
      quarterly &= first.plusMonths(3L * i).equals(current);
      annual &= first.plusYears(i).equals(current);
    }
    return fixed || monthly || quarterly || annual;
  }
}
