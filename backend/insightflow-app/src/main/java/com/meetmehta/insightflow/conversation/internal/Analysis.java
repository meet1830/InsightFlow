package com.meetmehta.insightflow.conversation.internal;

import com.meetmehta.insightflow.analysis.api.QueryPlanner.*;
import com.meetmehta.insightflow.analytics.api.MetricDefinition;
import com.meetmehta.insightflow.analytics.api.QueryExecutor.Answer;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Entity
@Table(name = "analyses")
class Analysis {
  enum Stage {
    QUEUED,
    PLANNING,
    VALIDATING,
    EXECUTING,
    DEFINITION,
    COMPLETED,
    EMPTY,
    CLARIFICATION,
    UNSUPPORTED,
    DENIED,
    TIMEOUT,
    CANCELLED,
    FAILED;

    boolean active() {
      return switch (this) {
        case QUEUED, PLANNING, VALIDATING, EXECUTING -> true;
        default -> false;
      };
    }
  }

  record Details(
      String message,
      List<AppliedValue> applied,
      Chart chart,
      Answer answer,
      JsonNode preview,
      MetricDefinition citation) {
    Details(
        String message, List<AppliedValue> applied, Chart chart, Answer answer, JsonNode preview) {
      this(
          message,
          applied,
          chart,
          answer,
          preview,
          answer == null ? null : MetricDefinition.forMetric(answer.plan().metric()));
    }

    static Details message(String text) {
      return new Details(text, List.of(), null, null, null);
    }
  }

  record Snapshot(
      String analysisId,
      String conversationId,
      long sequence,
      Stage stage,
      boolean active,
      int received,
      Details details) {}

  // Standalone analyses share their conversation's primary key until F011.
  @Id Long id;

  @Enumerated(EnumType.STRING)
  Stage stage;

  long revision;
  Instant updatedAt;

  @Column(columnDefinition = "text")
  String details;

  int received;

  protected Analysis() {}

  Analysis(long id) {
    this.id = id;
    stage = Stage.QUEUED;
    updatedAt = Instant.now();
    details = "{}";
  }

  Snapshot snapshot(JsonMapper json) {
    return new Snapshot(
        id.toString(),
        id.toString(),
        revision,
        stage,
        stage.active(),
        received,
        json.readValue(details, Details.class));
  }
}
