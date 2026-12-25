package com.meetmehta.insightflow.workspace.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.meetmehta.insightflow.generation.api.SqlGenerator.Change;
import com.meetmehta.insightflow.workspace.internal.QuestionService.*;
import java.util.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ConversationTest {
  private final JsonMapper json = new JsonMapper();
  private final Answer table = mock(Answer.class);
  private final Map<String, Object> input = new LinkedHashMap<>();

  ConversationTest() {
    when(table.question()).thenReturn("Compare revenue for 2025");
    when(table.rows())
        .thenReturn(IntStream.rangeClosed(1, 60).mapToObj(i -> List.of("Item " + i)).toList());
  }

  @Test
  void resolvesMultipleProductsAndPageRelativeRowsWithoutMistakingLimitsForReferences() {
    assertThat(SavedReferences.select("Top 10 products", List.of(table), input, true)).isNull();
    assertThat(input).isEmpty();
    assertThat(
            SavedReferences.select("Compare first and fifth products", List.of(table), input, true))
        .isNull();
    assertThat(input.get("selectedRows"))
        .isEqualTo(Map.of(1, List.of("Item 1"), 5, List.of("Item 5")));
    assertThat(SavedReferences.select("second row on page 2", List.of(table), input, true))
        .isNull();
    assertThat(input.get("selectedRows")).isEqualTo(Map.of(52, List.of("Item 52")));
  }

  @Test
  void linePointsFollowChartOrderAndNeverExposeNonSyntheticRows() {
    when(table.chart())
        .thenReturn(new ChartAnalyzer.Chart(0, 1, List.of(ChartAnalyzer.Type.LINE), true));
    assertThat(SavedReferences.select("second point", List.of(table), input, false)).isNotNull();
    assertThat(input).doesNotContainKey("selectedRows");
    assertThat(SavedReferences.select("second point", List.of(table), input, true)).isNull();
    assertThat(input.get("selectedRows")).isEqualTo(Map.of(59, List.of("Item 59")));
  }

  @Test
  void asksForTheCheckAndResumesAgainstTheOriginalSnapshot() {
    var second = mock(Answer.class);
    when(second.rows()).thenReturn(List.of(List.of("A"), List.of("B")));
    when(table.investigation())
        .thenReturn(new Investigation("FINISH", null, List.of(second), null));
    var saved = new Version(1, 1, null, null, null, table);
    var ambiguous = new Conversation(json, "Investigate row 2");
    ambiguous.resume(saved, saved, true);
    assertThat(ambiguous.clarification()).contains("Which check");
    var ask =
        new Notice(
            UUID.randomUUID(),
            "Investigate row 2",
            Kind.CLARIFICATION,
            ambiguous.clarification(),
            null);
    var resolved = new Conversation(json, "second check");
    resolved.resume(new Version(2, 2, null, null, ambiguous.finish(ask), ask), saved, true);
    assertThat(resolved.clarification()).isNull();
    assertThat(resolved.turn().context().get("selectedRows")).isEqualTo(Map.of(2, List.of("B")));
  }

  @Test
  void retainsEarlyConstraintsWhileEvictingMessagesByUtf8Size() {
    var first = new Conversation(json, "First");
    first
        .turn()
        .save()
        .accept(List.of(new Change("period", "2025"), new Change("filter.region", "Goa")));
    var memory = first.finish(table);
    for (int i = 0; i < 8; i++) {
      var turn = new Conversation(json, i == 6 ? "界".repeat(3000) : "Next " + i);
      var saved = new Version(i + 1, i + 1, null, null, memory, table);
      turn.resume(saved, saved, true);
      assertThat(turn.clarification()).isNull();
      assertThat(json.writeValueAsBytes(turn.turn().context()).length).isLessThanOrEqualTo(8192);
      turn.turn()
          .save()
          .accept(i == 2 ? List.of(new Change("filter.region", "Gujarat")) : List.of());
      memory = turn.finish(table);
      assertThat(memory.recent()).hasSize(2);
    }
    assertThat(memory.scope())
        .containsEntry("period", "2025")
        .containsEntry("filter.region", "Gujarat");
    when(table.rows()).thenReturn(List.of(List.of("界".repeat(3000))));
    var turn = new Conversation(json, "first row");
    var saved = new Version(9, 9, null, null, memory, table);
    turn.resume(saved, saved, true);
    assertThat(turn.clarification()).contains("narrow");
  }
}
