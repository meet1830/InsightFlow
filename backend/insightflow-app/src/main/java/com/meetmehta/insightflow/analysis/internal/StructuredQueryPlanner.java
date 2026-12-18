package com.meetmehta.insightflow.analysis.internal;

import static com.meetmehta.insightflow.analysis.api.QueryPlanner.Origin.*;
import static com.meetmehta.insightflow.analysis.internal.PlanningPeriod.DEMO_DATE;

import com.meetmehta.insightflow.analysis.api.QueryPlanner;
import com.meetmehta.insightflow.analytics.api.MetricDefinition;
import com.meetmehta.insightflow.analytics.api.QueryPlan;
import com.meetmehta.insightflow.analytics.api.QueryPlan.*;
import com.meetmehta.insightflow.analytics.api.SchemaCatalog;
import com.meetmehta.insightflow.knowledge.api.Glossary;
import java.util.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

@Service
class StructuredQueryPlanner implements QueryPlanner {
  private static final ModelGateway.Prompt<PlanDraft> PROMPT =
      new ModelGateway.Prompt<>("plan-v3", PlanDraft.class);
  private final SchemaContextProvider schemas;
  private final ModelGateway gateway;
  private final Glossary glossary;
  private final JsonMapper json;

  StructuredQueryPlanner(
      SchemaContextProvider schemas, ModelGateway gateway, JsonMapper json, Glossary glossary) {
    this.glossary = glossary;
    this.schemas = schemas;
    this.gateway = gateway;
    this.json = json;
  }

  @Override
  @PreAuthorize("hasRole('ANALYST')")
  public Result plan(String question) {
    if (question == null || question.isBlank())
      return new Clarification(Reason.QUESTION, List.of());
    try {
      var snapshot = schemas.getContext(question);
      var input = new LinkedHashMap<String, Object>();
      input.put("question", question);
      input.put("referenceDate", DEMO_DATE.toString());
      input.put("schema", snapshot.tables());
      var definitions = glossary.retrieve(question);
      if (definitions.isEmpty()) return Stopped.DEFINITION_UNAVAILABLE;
      input.put("definitions", definitions);
      input.put("shippingScope", ShippingState.values());
      PlanDraft draft;
      try {
        draft = gateway.generate(PROMPT, json.writeValueAsString(input));
      } catch (ModelGateway.ModelException ex) {
        if (ex.failure() != ModelGateway.Failure.JSON_FENCE) throw ex;
        input.put("correction", "JSON_ONLY");
        draft = gateway.generate(PROMPT, json.writeValueAsString(input));
      }
      var metric =
          switch (draft.action()) {
            case TREND, DEFINE_NET_REVENUE -> Metric.NET_REVENUE;
            case RANKING, DEFINE_UNIT_RETURN_RATE -> Metric.UNIT_RETURN_RATE;
            default -> null;
          };
      if (metric != null && !definitions.contains(MetricDefinition.forMetric(metric)))
        return Stopped.DEFINITION_UNAVAILABLE;
      if (draft.action() == PlanDraft.Action.DEFINE_NET_REVENUE
          || draft.action() == PlanDraft.Action.DEFINE_UNIT_RETURN_RATE) {
        if (draft.state() != PlanDraft.State.ALL_AUTHORIZED
            || !draft.period().isEmpty()
            || !draft.size().isEmpty()
            || draft.view() != PlanDraft.View.AUTO) return Stopped.UNSUPPORTED;
        return new Definition(MetricDefinition.forMetric(metric));
      }
      return normalize(draft, snapshot.version());
    } catch (SchemaCatalog.Unavailable ex) {
      return Stopped.SCHEMA_UNAVAILABLE;
    } catch (ModelGateway.ModelException ex) {
      return switch (ex.failure()) {
        case INVALID_RESPONSE, JSON_FENCE -> Stopped.INVALID_RESPONSE;
        case REFUSED -> Stopped.REFUSED;
        case TIMEOUT -> Stopped.TIMEOUT;
        default -> Stopped.UNAVAILABLE;
      };
    }
  }

  private Result normalize(PlanDraft draft, String version) {
    if (draft.action() == PlanDraft.Action.DENIED) return Stopped.DENIED;
    if (draft.action() == PlanDraft.Action.UNSUPPORTED || draft.state() == PlanDraft.State.OTHER)
      return Stopped.UNSUPPORTED;
    if (draft.action() == PlanDraft.Action.STANDALONE)
      return new Clarification(Reason.QUESTION, List.of());
    var state = ShippingState.valueOf(draft.state().name());
    var applied = new ArrayList<AppliedValue>();
    applied.add(
        new AppliedValue(
            "Shipping state",
            switch (state) {
              case ALL_AUTHORIZED -> "All authorized regions";
              case KARNATAKA -> "Karnataka";
              case MAHARASHTRA -> "Maharashtra";
            },
            state == ShippingState.ALL_AUTHORIZED ? DEFAULT : REQUESTED));
    if (draft.action() == PlanDraft.Action.AMBIGUOUS_REVENUE)
      return new Clarification(Reason.METRIC, applied);

    boolean trend = draft.action() == PlanDraft.Action.TREND;
    if (trend && !draft.size().isEmpty()) return Stopped.UNSUPPORTED;
    applied.add(
        new AppliedValue("Metric", trend ? "Net revenue" : "Category unit return rate", REQUESTED));
    var period = PlanningPeriod.resolve(draft.period(), DEMO_DATE);
    if (period == null) return new Clarification(Reason.PERIOD, applied);
    boolean relative = draft.period().endsWith("M");
    applied.add(new AppliedValue("Requested period", draft.period(), REQUESTED));
    if (relative)
      applied.add(new AppliedValue("Demo reference date", DEMO_DATE.toString(), DEFAULT));
    applied.add(
        new AppliedValue(
            "Dates (Asia/Kolkata)",
            period.start() + " through " + period.endExclusive().minusDays(1),
            RESOLVED));
    int limit = trend ? period.monthCount() : PlanDraft.positiveNumber(draft.size());
    if (limit == 0) return new Clarification(Reason.SIZE, applied);
    if (!trend) applied.add(new AppliedValue("Top categories", draft.size(), REQUESTED));
    var plan =
        new QueryPlan(
            version,
            trend ? Intent.TREND : Intent.RANKING,
            trend ? Metric.NET_REVENUE : Metric.UNIT_RETURN_RATE,
            trend ? Grouping.ORDER_MONTH : Grouping.CATEGORY,
            state,
            period.start(),
            period.endExclusive(),
            trend ? Ordering.MONTH_ASC : Ordering.RATE_DESC_CATEGORY_ID_ASC,
            limit);
    boolean automatic = draft.view() == PlanDraft.View.AUTO;
    Chart chart = automatic ? (trend ? Chart.LINE : Chart.BAR) : Chart.valueOf(draft.view().name());
    applied.add(new AppliedValue("Chart", chart.name(), automatic ? DEFAULT : REQUESTED));
    return new Candidate(plan, chart, applied);
  }
}
