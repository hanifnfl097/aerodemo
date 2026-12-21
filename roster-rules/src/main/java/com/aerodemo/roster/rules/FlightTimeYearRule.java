package com.aerodemo.roster.rules;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * R04: flight time per calendar year by departure, plus the crew member's baseline for that year
 * (flight time flown before the system holds data).
 */
public final class FlightTimeYearRule implements Rule {

  @Override
  public String id() {
    return "R04";
  }

  @Override
  public List<Violation> evaluate(RuleInput input) {
    RulesConfig config = input.config();
    Duration limit = config.flightTime().maxCalendarYear();
    List<Violation> violations = new ArrayList<>();
    for (Crew crew : input.crewToEvaluate()) {
      if (!config.flightTime().appliesTo(crew.roleGroup())) {
        continue;
      }
      CrewSchedule schedule = input.scheduleOf(crew);
      Map<Integer, List<Leg>> byYear = new TreeMap<>();
      for (Leg leg : schedule.legs()) {
        byYear
            .computeIfAbsent(leg.departure().atZone(input.zone()).getYear(), y -> new ArrayList<>())
            .add(leg);
      }
      byYear.forEach(
          (year, legs) -> {
            Duration baseline = crew.baselineFlightTimeByYear().getOrDefault(year, Duration.ZERO);
            Duration total = FlightTimes.total(legs).plus(baseline);
            if (!RollingFlightTime.above(total, limit, config.warnThresholdPercent())) {
              return;
            }
            var start = LocalDate.of(year, 1, 1).atStartOfDay(input.zone()).toInstant();
            var end = LocalDate.of(year + 1, 1, 1).atStartOfDay(input.zone()).toInstant();
            ViolationBuilder builder =
                total.compareTo(limit) > 0
                    ? ViolationBuilder.of("FLIGHT_TIME_YEAR_EXCEEDED", Severity.ERROR, id())
                        .crew(crew)
                        .hours(total, limit)
                        .param("year", String.valueOf(year))
                        .param("baseline", Fmt.duration(baseline))
                    : RollingFlightTime.nearlyReached(
                        id(), crew, total, limit, "jam terbang tahun " + year);
            violations.add(
                builder
                    .items(FlightTimeMonthRule.itemsOf(schedule, legs))
                    .window(start, end)
                    .build());
          });
    }
    return violations;
  }
}
