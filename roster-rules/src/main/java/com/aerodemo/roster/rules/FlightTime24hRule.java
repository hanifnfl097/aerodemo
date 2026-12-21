package com.aerodemo.roster.rules;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** R01: flight time within any 24 hours, for the groups in {@code flight-time.applies-to}. */
public final class FlightTime24hRule implements Rule {

  @Override
  public String id() {
    return "R01";
  }

  @Override
  public List<Violation> evaluate(RuleInput input) {
    RulesConfig.FlightTime config = input.config().flightTime();
    List<Violation> violations = new ArrayList<>();
    for (Crew crew : input.crewToEvaluate()) {
      if (!config.appliesTo(crew.roleGroup())) {
        continue;
      }
      CrewSchedule schedule = input.scheduleOf(crew);
      List<WindowMerger.Window> above =
          RollingFlightTime.windowsAbove(schedule.legs(), Duration.ofHours(24), config.max24h());
      for (WindowMerger.Window worst : WindowMerger.worstPerGroup(above)) {
        violations.add(
            ViolationBuilder.of("FLIGHT_TIME_24H_EXCEEDED", Severity.ERROR, id())
                .crew(crew)
                .items(schedule.itemsFlyingIn(worst.start(), worst.end()))
                .window(worst.start(), worst.end())
                .hours(worst.value(), config.max24h())
                .param("from", Fmt.dateTime(worst.start(), input.zone()))
                .param("to", Fmt.dateTime(worst.end(), input.zone()))
                .build());
      }
    }
    return violations;
  }
}
