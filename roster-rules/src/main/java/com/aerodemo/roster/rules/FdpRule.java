package com.aerodemo.roster.rules;

import java.util.ArrayList;
import java.util.List;

/** R05: each duty's flight duty period (report to release) is at most {@code fdp.max}. */
public final class FdpRule implements Rule {

  @Override
  public String id() {
    return "R05";
  }

  @Override
  public List<Violation> evaluate(RuleInput input) {
    List<Violation> violations = new ArrayList<>();
    for (Crew crew : input.crewToEvaluate()) {
      CrewSchedule schedule = input.scheduleOf(crew);
      for (Duty duty : schedule.duties()) {
        if (duty.fdp().compareTo(input.config().fdpMax()) <= 0) {
          continue;
        }
        violations.add(
            ViolationBuilder.of("FDP_EXCEEDED", Severity.ERROR, id())
                .crew(crew)
                .item(schedule.itemOf(duty.pairingId()))
                .window(duty.report(), duty.release())
                .hours(duty.fdp(), input.config().fdpMax())
                .param("date", Fmt.date(duty.report().atZone(input.zone()).toLocalDate()))
                .param("report", Fmt.dateTime(duty.report(), input.zone()))
                .param("release", Fmt.dateTime(duty.release(), input.zone()))
                .build());
      }
    }
    return violations;
  }
}
