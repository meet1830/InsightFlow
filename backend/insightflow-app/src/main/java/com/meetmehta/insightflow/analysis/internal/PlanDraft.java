package com.meetmehta.insightflow.analysis.internal;

/** Closed vocabulary for model output. No free-form instructions or identifiers. */
record PlanDraft(Action action, State state, String period, String size, View view)
    implements ModelGateway.Correctable {
  enum Action {
    TREND,
    RANKING,
    AMBIGUOUS_REVENUE,
    STANDALONE,
    UNSUPPORTED,
    DENIED
  }

  enum State {
    ALL_AUTHORIZED,
    MAHARASHTRA,
    KARNATAKA,
    OTHER
  }

  enum View {
    AUTO,
    LINE,
    BAR,
    TABLE
  }

  @Override
  public boolean canCorrectFormat() {
    return state != State.OTHER
        && (action == Action.TREND && size.isEmpty()
            || action == Action.RANKING && size.matches("[1-9]|10"))
        && PlanningPeriod.resolve(period, PlanningPeriod.DEMO_DATE) != null;
  }
}
