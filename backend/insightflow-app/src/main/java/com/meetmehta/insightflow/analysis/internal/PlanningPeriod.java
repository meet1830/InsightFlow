package com.meetmehta.insightflow.analysis.internal;

import java.time.*;
import java.time.temporal.ChronoUnit;

record PlanningPeriod(LocalDate start, LocalDate endExclusive) {
  // F003 snapshot is fixed at midnight in Asia/Kolkata.
  static final LocalDate DEMO_DATE = LocalDate.of(2026, 12, 1);

  static PlanningPeriod resolve(String period, LocalDate today) {
    if (period.endsWith("M")) {
      int months = PlanDraft.positiveNumber(period.substring(0, period.length() - 1));
      if (months == 0) return null;
      var end = today.withDayOfMonth(1);
      var start = end.minusMonths(months);
      return start.getYear() >= 1 ? new PlanningPeriod(start, end) : null;
    }
    if (!period.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}/[0-9]{4}-[0-9]{2}-[0-9]{2}")) return null;
    try {
      var start = LocalDate.parse(period.substring(0, 10));
      var end = LocalDate.parse(period.substring(11));
      if (start.getYear() >= 1 && !end.isBefore(start))
        return new PlanningPeriod(start, end.plusDays(1));
    } catch (DateTimeException invalid) {
      // Ask for a valid calendar period rather than silently adjusting it.
    }
    return null;
  }

  int monthCount() {
    return 1
        + (int)
            ChronoUnit.MONTHS.between(
                YearMonth.from(start), YearMonth.from(endExclusive.minusDays(1)));
  }
}
