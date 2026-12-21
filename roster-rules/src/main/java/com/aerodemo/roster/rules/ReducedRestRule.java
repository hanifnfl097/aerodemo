package com.aerodemo.roster.rules;

import java.util.ArrayList;
import java.util.List;

/**
 * R07 (cabin crew): a rest from {@code min-cabin} up to but below {@code standard-cabin} is reduced
 * rest (WARNING); the rest after the next duty must then be at least {@code compensatory-cabin}
 * (ERROR otherwise). Without a following duty in the data there is nothing to check.
 */
public final class ReducedRestRule implements Rule {

  @Override
  public String id() {
    return "R07";
  }

  @Override
  public List<Violation> evaluate(RuleInput input) {
    RulesConfig.Rest config = input.config().rest();
    List<Violation> violations = new ArrayList<>();
    for (Crew crew : input.crewToEvaluate()) {
      if (crew.roleGroup() != RoleGroup.CABIN) {
        continue;
      }
      CrewSchedule schedule = input.scheduleOf(crew);
      List<RestPeriods.Rest> rests = RestPeriods.of(schedule).rests();
      for (int i = 0; i < rests.size(); i++) {
        RestPeriods.Rest rest = rests.get(i);
        if (!rest.evaluated()
            || rest.length().compareTo(config.minCabin()) < 0
            || rest.length().compareTo(config.standardCabin()) >= 0) {
          continue;
        }
        violations.add(
            RestPeriods.withDuties(
                    ViolationBuilder.of("REDUCED_REST_USED", Severity.WARNING, id()).crew(crew),
                    schedule,
                    rest)
                .hours(rest.length(), config.standardCabin())
                .param("standard", Fmt.duration(config.standardCabin()))
                .param("compensatory", Fmt.duration(config.compensatoryCabin()))
                .build());
        if (i + 1 < rests.size()) {
          RestPeriods.Rest following = rests.get(i + 1);
          if (following.evaluated()
              && following.length().compareTo(config.compensatoryCabin()) < 0) {
            violations.add(
                RestPeriods.withDuties(
                        ViolationBuilder.of("COMPENSATORY_REST_MISSING", Severity.ERROR, id())
                            .crew(crew),
                        schedule,
                        following)
                    .hours(following.length(), config.compensatoryCabin())
                    .build());
          }
        }
      }
    }
    return violations;
  }
}
