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
      new ModelGateway.Prompt<>("plan-v4", PlanDraft.class);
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
    return plan(question, new Memory(null, null));
  }

  @Override
  @PreAuthorize("hasRole('ANALYST')")
  public Result plan(String question, Memory memory) {
    if (question == null || question.isBlank())
      return new Clarification(Reason.QUESTION, List.of());
    try {
      var snapshot = schemas.getContext(question);
      var input = new LinkedHashMap<String, Object>();
      input.put("question", question);
      input.put("referenceDate", DEMO_DATE.toString());
      input.put("schema", snapshot.tables());
      String retrieval = question;
      if (memory.base() != null || memory.pending() != null) {
        input.put("memory", memory);
        retrieval +=
            " "
                + (memory.base() == null ? "" : metricName(memory.base()))
                + " "
                + (memory.pending() == null ? "" : metricName(memory.pending()));
      }
      var definitions = glossary.retrieve(retrieval);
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
      return resolve(draft, memory, snapshot.version(), definitions);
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

  private static String metricName(Fields fields) {
    return fields.intent() == Intent.TREND ? "net revenue" : "category unit return rate";
  }

  private Result resolve(
      PlanDraft draft, Memory memory, String version, List<MetricDefinition> definitions) {
    if (draft.action() == PlanDraft.Action.DENIED) return Stopped.DENIED;
    if (draft.state() == PlanDraft.State.OTHER || draft.action() == PlanDraft.Action.UNSUPPORTED)
      return Stopped.UNSUPPORTED;
    var changes = draft;
    boolean compare = draft.action() == PlanDraft.Action.COMPARE;
    Fields source =
        switch (draft.action()) {
          case REFINE, COMPARE, DEFINE_CURRENT -> memory.base();
          case ANSWER -> memory.pending();
          default -> null;
        };
    switch (draft.action()) {
      case DEFINE_CURRENT -> {
        if (source == null) return new Clarification(Reason.QUESTION, List.of());
        draft =
            new PlanDraft(
                source.intent() == Intent.TREND
                    ? PlanDraft.Action.DEFINE_NET_REVENUE
                    : PlanDraft.Action.DEFINE_UNIT_RETURN_RATE,
                draft.state(),
                draft.period(),
                draft.size(),
                draft.view());
      }
      case ANSWER, REFINE, COMPARE -> {
        if (source == null) return new Clarification(Reason.QUESTION, List.of());
        if (compare && source.intent() != Intent.TREND) return Stopped.UNSUPPORTED;
        draft =
            new PlanDraft(
                source.intent() == Intent.TREND ? PlanDraft.Action.TREND : PlanDraft.Action.RANKING,
                draft.state() == PlanDraft.State.INHERIT
                    ? PlanDraft.State.valueOf(source.state().name())
                    : draft.state(),
                draft.period().isEmpty() ? source.period() : draft.period(),
                draft.size().isEmpty() ? source.size() : draft.size(),
                draft.view());
      }
      default -> {}
    }
    if (draft.state() == PlanDraft.State.INHERIT)
      return new Clarification(Reason.QUESTION, List.of());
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
    var result = normalize(draft, version, changes, source);
    if (!compare || !(result instanceof Candidate candidate)) return result;
    return compareWithPreviousYear(candidate);
  }

  private Result compareWithPreviousYear(Candidate candidate) {
    var applied = new ArrayList<>(candidate.applied());
    var plan = candidate.plan();
    if (plan.startInclusive().getYear() <= 1) return Stopped.UNSUPPORTED;
    var start = plan.startInclusive().minusYears(1);
    var end =
        plan.endExclusive().getDayOfMonth() == 1
            ? plan.endExclusive().minusYears(1)
            : plan.endExclusive().minusDays(1).minusYears(1).plusDays(1);
    var previous =
        new QueryPlan(
            plan.schemaVersion(),
            plan.intent(),
            plan.metric(),
            plan.groupBy(),
            plan.shippingState(),
            start,
            end,
            plan.ordering(),
            new PlanningPeriod(start, end).monthCount());
    applied.add(
        new AppliedValue("Previous year", start + " through " + end.minusDays(1), RESOLVED));
    return new Candidate(candidate.plan(), candidate.chart(), applied, previous);
  }

  private Result normalize(PlanDraft draft, String version, PlanDraft changes, Fields source) {
    boolean inheritedPeriod = source != null && changes.period().isEmpty();
    Origin metricOrigin =
        source != null && source.missing() != Reason.METRIC ? INHERITED : REQUESTED;
    Origin sizeOrigin = source != null && changes.size().isEmpty() ? INHERITED : REQUESTED;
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
            changes.state() == PlanDraft.State.INHERIT
                ? INHERITED
                : state == ShippingState.ALL_AUTHORIZED && source == null ? DEFAULT : REQUESTED));
    var period = PlanningPeriod.resolve(draft.period(), DEMO_DATE);
    var dates = period == null ? "" : period.start() + "/" + period.endExclusive().minusDays(1);
    if (draft.action() == PlanDraft.Action.AMBIGUOUS_REVENUE)
      return new Clarification(
          Reason.METRIC, applied, new Fields(Intent.TREND, state, dates, "", Reason.METRIC));

    boolean trend = draft.action() == PlanDraft.Action.TREND;
    if (trend && !draft.size().isEmpty()) return Stopped.UNSUPPORTED;
    applied.add(
        new AppliedValue(
            "Metric", trend ? "Net revenue" : "Category unit return rate", metricOrigin));
    applied.add(new AppliedValue("Grouping", trend ? "Order month" : "Category", metricOrigin));
    if (period == null) {
      String size = PlanDraft.positiveNumber(draft.size()) > 0 ? draft.size() : "";
      if (!size.isEmpty()) applied.add(new AppliedValue("Top categories", size, sizeOrigin));
      return new Clarification(
          Reason.PERIOD,
          applied,
          new Fields(trend ? Intent.TREND : Intent.RANKING, state, "", size, Reason.PERIOD));
    }
    boolean relative = draft.period().endsWith("M");
    applied.add(
        new AppliedValue(
            "Requested period", draft.period(), inheritedPeriod ? INHERITED : REQUESTED));
    if (relative)
      applied.add(new AppliedValue("Demo reference date", DEMO_DATE.toString(), DEFAULT));
    applied.add(
        new AppliedValue(
            "Dates (Asia/Kolkata)",
            period.start() + " through " + period.endExclusive().minusDays(1),
            inheritedPeriod ? INHERITED : RESOLVED));
    int limit = trend ? period.monthCount() : PlanDraft.positiveNumber(draft.size());
    if (limit == 0)
      return new Clarification(
          Reason.SIZE, applied, new Fields(Intent.RANKING, state, dates, "", Reason.SIZE));
    if (!trend) applied.add(new AppliedValue("Top categories", draft.size(), sizeOrigin));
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
