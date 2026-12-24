package com.meetmehta.insightflow.workspace.internal;

import com.meetmehta.insightflow.generation.api.SqlGenerator.*;
import com.meetmehta.insightflow.workspace.internal.QuestionService.Answer;
import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeParseException;
import java.util.*;

record Findings(List<Measurement> measured, String hypothesis, List<String> limitations) {
  private static final Set<String> PERIOD_TYPES = Set.of("date", "timestamp", "timestamptz");

  record Cell(int check, int row, int column, String value, String period) {}

  record Measurement(String label, Cell current, Cell earlier, String direction) {}

  static Findings resolve(Stop stop, List<Observation> observations, List<Answer> answers) {
    var measured = new LinkedHashSet<Measurement>();
    var limits = new LinkedHashSet<String>();
    var selections = stop.findings() == null ? List.<Selection>of() : stop.findings();
    if (selections.size() > 12) limits.add("Only the first twelve selections were reviewed.");
    for (var selection : selections.stream().limit(12).toList()) {
      if (selection == null
          || !within(selection.check(), observations.size())
          || observations.get(selection.check() - 1).summary() == null) {
        limits.add("A reference did not point to a complete check.");
        continue;
      }
      var answer = answers.get(selection.check() - 1);
      var current = cell(answer, selection, selection.row());
      var earlier = cell(answer, selection, selection.earlierRow());
      if (current == null || (selection.earlierRow() != null && earlier == null)) {
        limits.add("A referenced value was missing or invalid.");
        continue;
      }
      String label = answer.columns().get(selection.column() - 1).label();
      String direction = null;
      if (earlier != null) {
        if (ordered(answer, earlier.period(), current.period())) {
          int change = new BigDecimal(current.value()).compareTo(new BigDecimal(earlier.value()));
          direction = change > 0 ? "rose" : change < 0 ? "fell" : "held steady";
        } else {
          limits.add("Periods could not be ordered reliably. Values are shown separately.");
          measured.add(new Measurement(label, earlier, null, null));
          earlier = null;
        }
      }
      measured.add(new Measurement(label, current, earlier, direction));
    }
    if (measured.isEmpty())
      limits.add("No numerical findings could be verified. Inspect the check results below.");
    if (observations.stream().anyMatch(o -> o.summary() == null))
      limits.add("Checks without a complete eligible summary were excluded from findings.");
    limits.add(
        switch (Objects.toString(stop.gap(), "")) {
          case "ATTRIBUTION" ->
              "Marketing attribution is missing. The results cannot establish whether increasing spend would raise sales.";
          case "PERIOD" -> "The comparison period is missing or incomplete.";
          case "DATA" -> "Required data is missing.";
          default -> "These checks alone cannot establish cause and effect.";
        });
    String hypothesis =
        switch (Objects.toString(stop.hypothesis(), "")) {
          case "VOLUME" -> "Could changes in volume help explain the result?";
          case "MIX" -> "Could the mix of products or customers have changed?";
          case "TIMING" -> "Could timing differences affect the comparison?";
          case "ACQUISITION" -> "Could customer acquisition have changed?";
          default -> null;
        };
    return new Findings(List.copyOf(measured), hypothesis, List.copyOf(limits));
  }

  private static boolean within(Integer index, int size) {
    return index != null && index >= 1 && index <= size;
  }

  private static Cell cell(Answer answer, Selection selection, Integer row) {
    if (answer.truncated()
        || !within(row, answer.rows().size())
        || !within(selection.column(), answer.columns().size())) return null;
    var values = answer.rows().get(row - 1);
    String value = values.get(selection.column() - 1);
    if (value == null) return null;
    try {
      new BigDecimal(value);
    } catch (NumberFormatException invalid) {
      return null;
    }
    String period = null;
    for (int i = 0; i < answer.columns().size(); i++) {
      if (PERIOD_TYPES.contains(answer.columns().get(i).postgresType())) {
        if (values.get(i) == null || period != null) {
          period = null;
          break;
        }
        period = values.get(i);
      }
    }
    return new Cell(selection.check(), row, selection.column(), value, period);
  }

  private static boolean ordered(Answer answer, String before, String after) {
    if (before == null || after == null) return false;
    // A repeated period can indicate other grouping dimensions. Avoid comparing groups.
    for (int i = 0; i < answer.columns().size(); i++) {
      String type = answer.columns().get(i).postgresType();
      if (!PERIOD_TYPES.contains(type)) continue;
      Set<String> periods = new HashSet<>();
      for (var row : answer.rows())
        if (row.get(i) == null || !periods.add(row.get(i))) return false;
      try {
        return switch (type) {
          case "date" -> LocalDate.parse(before).isBefore(LocalDate.parse(after));
          case "timestamptz" -> OffsetDateTime.parse(before).isBefore(OffsetDateTime.parse(after));
          default -> LocalDateTime.parse(before).isBefore(LocalDateTime.parse(after));
        };
      } catch (DateTimeParseException invalid) {
        return false;
      }
    }
    return false;
  }
}
