package com.aerodemo.roster.rules;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * R06: rest between consecutive duties is at least {@code rest.min-cockpit} for cockpit crew and
 * {@code rest.min-cabin} for cabin crew. Cabin rest between the two minimums is R07's business.
 */
public final class MinimumRestRule implements Rule {

  @Override
  public String id() {
    return "R06";
  }

  @Override
  public List<Violation> evaluate(RuleInput input) {
    RulesConfig.Rest config = input.config().rest();
    List<Violation> violations = new ArrayList<>();
    for (Crew crew : input.crewToEvaluate()) {
      Duration minimum =
          crew.roleGroup() == RoleGroup.COCKPIT ? config.minCockpit() : config.minCabin();
      CrewSchedule schedule = input.scheduleOf(crew);
      for (RestPeriods.Rest rest : RestPeriods.of(schedule).rests()) {
        if (!rest.evaluated() || rest.length().compareTo(minimum) >= 0) {
          continue;
        }
        violations.add(
            RestPeriods.withDuties(
                    ViolationBuilder.of("REST_TOO_SHORT", Severity.ERROR, id()).crew(crew),
                    schedule,
                    rest)
                .hours(rest.length(), minimum)
                .param("release", Fmt.dateTime(rest.previous().release(), input.zone()))
                .param("nextReport", Fmt.dateTime(rest.next().report(), input.zone()))
                .build());
      }
    }
    return violations;
  }
}
