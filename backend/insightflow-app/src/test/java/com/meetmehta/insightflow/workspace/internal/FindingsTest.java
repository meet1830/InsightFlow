package com.meetmehta.insightflow.workspace.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.meetmehta.insightflow.execution.api.QueryExecutor.Column;
import com.meetmehta.insightflow.generation.api.SqlGenerator.*;
import com.meetmehta.insightflow.workspace.internal.QuestionService.Answer;
import com.meetmehta.insightflow.workspace.internal.QuestionService.Kind;
import java.util.*;
import org.junit.jupiter.api.Test;

class FindingsTest {
  private Findings compare(List<List<String>> rows, boolean truncated) {
    var columns = List.of(new Column("period", 91, "date"), new Column("sales", 2, "numeric"));
    var answer =
        new Answer(
            UUID.randomUUID(),
            "Compare sales",
            Kind.TABLE,
            List.of(),
            "",
            List.of(),
            List.of(),
            columns,
            rows,
            truncated,
            List.of(),
            null,
            null,
            new Check("Sales", null),
            null);
    var observation =
        new Observation(
            1,
            "Sales",
            rows.size(),
            truncated,
            null,
            new Summary(List.of("period", "sales"), rows));
    return Findings.resolve(
        new Stop("FINISH", List.of(new Selection(1, 2, 2, 1)), null, null),
        List.of(observation),
        List.of(answer));
  }

  @Test
  void comparesExactDecimalsAndPreservesBothSources() {
    var result =
        compare(
            List.of(
                List.of("2025-01-01", "9007199254740993.02"),
                List.of("2026-01-01", "9007199254740993.01")),
            false);
    var measurement = result.measured().getFirst();
    assertThat(measurement.direction()).isEqualTo("fell");
    assertThat(measurement.earlier().row()).isOne();
    assertThat(measurement.current().value()).isEqualTo("9007199254740993.01");
  }

  @Test
  void ambiguousPeriodsStaySeparate() {
    var result =
        compare(
            List.of(
                List.of("2025-01-01", "5"), List.of("2026-01-01", "3"), List.of("2026-01-01", "4")),
            false);
    assertThat(result.measured()).hasSize(2).allMatch(item -> item.direction() == null);
  }

  @Test
  void nullOrTruncatedCellsCannotSupportComparisons() {
    var first = List.of("2025-01-01", "5");
    assertThat(compare(List.of(first, Arrays.asList("2026-01-01", null)), false).measured())
        .isEmpty();
    assertThat(compare(List.of(first, List.of("2026-01-01", "3")), true).measured()).isEmpty();
  }
}
