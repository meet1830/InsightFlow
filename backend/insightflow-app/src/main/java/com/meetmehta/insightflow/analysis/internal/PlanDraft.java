package com.meetmehta.insightflow.analysis.internal;

/** Closed vocabulary for model output. No free-form instructions or identifiers. */
record PlanDraft(Action action, State state, String period, String size, View view)
    implements ModelGateway.Correctable {
  enum Action {
    DEFINE_NET_REVENUE,
    DEFINE_UNIT_RETURN_RATE,
    REFINE,
    ANSWER,
    COMPARE,
    DEFINE_CURRENT,
    TREND,
    RANKING,
    AMBIGUOUS_REVENUE,
    STANDALONE,
    UNSUPPORTED,
    DENIED
  }

  enum State {
    INHERIT,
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

  static int positiveNumber(String value) {
    if (!value.matches("[1-9][0-9]*")) return 0;
    try {
      return Integer.parseInt(value);
    } catch (NumberFormatException overflow) {
      return 0;
    }
  }

  @Override
  public boolean canCorrectFormat() {
    return state != State.OTHER
        && (action == Action.TREND && size.isEmpty()
            || action == Action.RANKING && positiveNumber(size) > 0)
        && PlanningPeriod.resolve(period, PlanningPeriod.DEMO_DATE) != null;
  }
}
