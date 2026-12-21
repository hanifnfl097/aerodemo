package com.aerodemo.roster.rules;

import java.time.Duration;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** R03: flight time per calendar month in the calendar zone, by departure time. */
public final class FlightTimeMonthRule implements Rule {

  @Override
  public String id() {
    return "R03";
  }

  @Override
  public List<Violation> evaluate(RuleInput input) {
    RulesConfig config = input.config();
    Duration limit = config.flightTime().maxCalendarMonth();
    List<Violation> violations = new ArrayList<>();
    for (Crew crew : input.crewToEvaluate()) {
      if (!config.flightTime().appliesTo(crew.roleGroup())) {
        continue;
      }
      CrewSchedule schedule = input.scheduleOf(crew);
      Map<YearMonth, List<Leg>> byMonth = new TreeMap<>();
      for (Leg leg : schedule.legs()) {
        byMonth
            .computeIfAbsent(
                YearMonth.from(leg.departure().atZone(input.zone())), m -> new ArrayList<>())
            .add(leg);
      }
      byMonth.forEach(
          (month, legs) -> {
            Duration total = FlightTimes.total(legs);
            if (!RollingFlightTime.above(total, limit, config.warnThresholdPercent())) {
              return;
            }
            var start = month.atDay(1).atStartOfDay(input.zone()).toInstant();
            var end = month.plusMonths(1).atDay(1).atStartOfDay(input.zone()).toInstant();
            ViolationBuilder builder =
                total.compareTo(limit) > 0
                    ? ViolationBuilder.of("FLIGHT_TIME_MONTH_EXCEEDED", Severity.ERROR, id())
                        .crew(crew)
                        .hours(total, limit)
                        .param("month", Fmt.month(month))
                    : RollingFlightTime.nearlyReached(
                        id(), crew, total, limit, "jam terbang bulan " + Fmt.month(month));
            violations.add(builder.items(itemsOf(schedule, legs)).window(start, end).build());
          });
    }
    return violations;
  }

  /** Items owning the given legs. */
  static List<CrewSchedule.Item> itemsOf(CrewSchedule schedule, List<Leg> legs) {
    return schedule.items().stream()
        .filter(i -> i.pairing().legs().stream().anyMatch(legs::contains))
        .toList();
  }
}
