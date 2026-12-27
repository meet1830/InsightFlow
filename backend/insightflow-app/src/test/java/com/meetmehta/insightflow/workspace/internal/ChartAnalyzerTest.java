package com.meetmehta.insightflow.workspace.internal;

import static com.meetmehta.insightflow.workspace.internal.ChartAnalyzer.Type.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.meetmehta.insightflow.execution.api.QueryExecutor.Column;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class ChartAnalyzerTest {
  private static final Column VALUE = new Column("sales_inr", 2, "numeric");
  private static final Column NAME = new Column("name", 12, "text");
  private static final List<Column> COLUMNS = List.of(NAME, VALUE);

  @Test
  void descendingMonthsOfferChronologicalLinesWithoutChangingRows() {
    var rows = List.of(List.of("2026-02", "0"), List.of("2026-01", "-3.50"));
    var chart = ChartAnalyzer.analyze(COLUMNS, rows, false);
    assertThat(chart.types()).containsExactly(LINE, BAR);
    assertThat(chart.reverseLine()).isTrue();
    assertThat(rows.getFirst().getFirst()).isEqualTo("2026-02");
  }

  @Test
  void numericYearsCanBeDimensionsButIdentifiersAreNotMeasures() {
    var rows = List.of(List.of("2025", "1"), List.of("2026", "2"));
    var year = new Column("year", 4, "int4");
    assertThat(ChartAnalyzer.analyze(List.of(year, VALUE), rows, false).types())
        .containsExactly(LINE, BAR);
    assertThat(
            ChartAnalyzer.analyze(List.of(NAME, new Column("product_id", 4, "int4")), rows, false))
        .isNull();
    assertThat(
            ChartAnalyzer.analyze(
                List.of(NAME, VALUE, new Column("units", 4, "int4")), rows, false))
        .isNull();
  }

  @Test
  void individualOrderTimestampsDoNotBecomeATrend() {
    var columns =
        List.of(
            new Column("order_id", 4, "int4"), new Column("created_at", 93, "timestamp"), VALUE);
    var rows =
        List.of(List.of("1", "2026-01-01T10:00", "1"), List.of("2", "2026-01-01T11:00", "2"));
    assertThat(ChartAnalyzer.analyze(columns, rows, false)).isNull();
  }

  @Test
  void longDailySeriesAllowOnlyLinesAndNeverSample() {
    var rows =
        IntStream.range(0, 367)
            .mapToObj(i -> List.of(LocalDate.of(2025, 1, 1).plusDays(i).toString(), "1"))
            .toList();
    var columns = List.of(new Column("day", 91, "date"), VALUE);
    assertThat(ChartAnalyzer.analyze(columns, rows.subList(0, 366), false).types())
        .containsExactly(LINE);
    assertThat(ChartAnalyzer.analyze(columns, rows, false)).isNull();
    assertThat(
            ChartAnalyzer.analyze(
                COLUMNS,
                rows.subList(0, 31).stream()
                    .map(row -> List.of("Category " + row.getFirst(), "1"))
                    .toList(),
                false))
        .isNull();
  }

  @Test
  void partialAmbiguousOrImpreciseResultsStayTableOnly() {
    var first = List.of("A", "1");
    var rows = List.of(first, List.of("B", "0"));
    assertThat(ChartAnalyzer.analyze(COLUMNS, rows, false).types()).containsExactly(BAR);
    assertThat(ChartAnalyzer.analyze(COLUMNS, rows, true)).isNull();
    assertThat(ChartAnalyzer.analyze(COLUMNS, List.of(), false)).isNull();
    assertThat(ChartAnalyzer.analyze(COLUMNS, List.of(first), false)).isNull();
    assertThat(ChartAnalyzer.analyze(COLUMNS, List.of(first, first), false)).isNull();
    for (String bad :
        Arrays.asList(null, "NaN", "Infinity", "9007199254740993.01", "0.1234567890123456789")) {
      assertThat(ChartAnalyzer.analyze(COLUMNS, List.of(first, Arrays.asList("B", bad)), false))
          .isNull();
    }
  }
}
