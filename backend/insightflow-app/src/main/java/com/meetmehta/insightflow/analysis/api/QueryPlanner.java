package com.meetmehta.insightflow.analysis.api;

import com.meetmehta.insightflow.analytics.api.MetricDefinition;
import com.meetmehta.insightflow.analytics.api.QueryPlan;
import java.util.List;

public interface QueryPlanner {
  Result plan(String question);

  sealed interface Result permits Candidate, Clarification, Stopped, Definition {}

  record Definition(MetricDefinition citation) implements Result {}

  enum Chart {
    LINE,
    BAR,
    TABLE
  }

  enum Origin {
    REQUESTED,
    RESOLVED,
    DEFAULT
  }

  record AppliedValue(String parameter, String value, Origin origin) {}

  record Candidate(QueryPlan plan, Chart chart, List<AppliedValue> applied) implements Result {
    public Candidate {
      applied = List.copyOf(applied);
    }
  }

  record Clarification(Reason reason, List<AppliedValue> applied) implements Result {
    public Clarification {
      applied = List.copyOf(applied);
    }
  }

  enum Reason {
    METRIC("Do you mean net revenue after settled refunds?"),
    PERIOD("Which calendar period should I use?"),
    SIZE("How many categories should I rank (positive whole number)?"),
    QUESTION("Please provide a complete, standalone question.");
    public final String message;

    Reason(String message) {
      this.message = message;
    }
  }

  enum Stopped implements Result {
    DEFINITION_UNAVAILABLE("The approved metric definition is unavailable."),
    UNSUPPORTED("This analysis or filter is unavailable."),
    DENIED("This request is not permitted."),
    SCHEMA_UNAVAILABLE("Analytics metadata is unavailable."),
    INVALID_RESPONSE("The model did not produce a valid plan."),
    REFUSED("The model could not complete this request."),
    TIMEOUT("Planning timed out."),
    UNAVAILABLE("The planning model is unavailable.");
    public final String message;

    Stopped(String message) {
      this.message = message;
    }
  }
}
