package com.aerodemo.roster.rules;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * R08: in every window of {@code window-days} calendar days, the longest stretch free of duty
 * (including the stretches at the window's edges) is at least {@code min-free-period}. Windows run
 * from the first duty's date F to the last release date L; a window reaching beyond L is not
 * evaluated, so missing data never causes a violation. Consecutive violating windows merge.
 */
public final class WeeklyRestRule implements Rule {

  @Override
  public String id() {
    return "R08";
  }

  @Override
  public List<Violation> evaluate(RuleInput input) {
    RulesConfig.WeeklyFree config = input.config().weeklyFree();
    List<Violation> violations = new ArrayList<>();
    for (Crew crew : input.crewToEvaluate()) {
      CrewSchedule schedule = input.scheduleOf(crew);
      List<Duty> duties = schedule.duties();
      if (duties.isEmpty()) {
        continue;
      }
      LocalDate first = duties.getFirst().report().atZone(input.zone()).toLocalDate();
      LocalDate last =
          duties.stream()
              .map(Duty::release)
              .max(Instant::compareTo)
              .orElseThrow()
              .atZone(input.zone())
              .toLocalDate();
      LocalDate runStart = null;
      LocalDate runEnd = null;
      Duration runWorst = null;
      for (LocalDate day = first;
          !day.isAfter(last.minusDays(config.windowDays() - 1L));
          day = day.plusDays(1)) {
        Instant from = day.atStartOfDay(input.zone()).toInstant();
        Instant to = day.plusDays(config.windowDays()).atStartOfDay(input.zone()).toInstant();
        Duration longest = longestFree(duties, from, to);
        if (longest.compareTo(config.minFreePeriod()) < 0) {
          if (runStart == null) {
            runStart = day;
            runWorst = longest;
          } else if (longest.compareTo(runWorst) < 0) {
            runWorst = longest;
          }
          runEnd = day;
        } else if (runStart != null) {
          violations.add(violation(input, schedule, runStart, runEnd, runWorst));
          runStart = null;
        }
      }
      if (runStart != null) {
        violations.add(violation(input, schedule, runStart, runEnd, runWorst));
      }
    }
    return violations;
  }

  /** Longest gap without duty inside {@code [from, to)}, edges included. */
  static Duration longestFree(List<Duty> duties, Instant from, Instant to) {
    Duration longest = Duration.ZERO;
    Instant cursor = from;
    for (Duty duty : duties) {
      Instant start = duty.report().isAfter(from) ? duty.report() : from;
      Instant end = duty.release().isBefore(to) ? duty.release() : to;
      if (!start.isBefore(end)) {
        continue;
      }
      if (start.isAfter(cursor)) {
        Duration gap = Duration.between(cursor, start);
        longest = gap.compareTo(longest) > 0 ? gap : longest;
      }
      if (end.isAfter(cursor)) {
        cursor = end;
      }
    }
    if (to.isAfter(cursor)) {
      Duration gap = Duration.between(cursor, to);
      longest = gap.compareTo(longest) > 0 ? gap : longest;
    }
    return longest;
  }

  private Violation violation(
      RuleInput input,
      CrewSchedule schedule,
      LocalDate firstDay,
      LocalDate lastDay,
      Duration worst) {
    int days = input.config().weeklyFree().windowDays();
    Instant from = firstDay.atStartOfDay(input.zone()).toInstant();
    Instant to = lastDay.plusDays(days).atStartOfDay(input.zone()).toInstant();
    ViolationBuilder builder =
        ViolationBuilder.of("WEEKLY_REST_MISSING", Severity.ERROR, id())
            .crew(schedule.crew())
            .window(from, to)
            .hours(worst, input.config().weeklyFree().minFreePeriod())
            .param("from", Fmt.date(firstDay))
            .param("to", Fmt.date(lastDay.plusDays(days - 1L)));
    for (Duty duty : schedule.duties()) {
      if (duty.report().isBefore(to) && duty.release().isAfter(from)) {
        builder.item(schedule.itemOf(duty.pairingId()));
      }
    }
    return builder.build();
  }
}
