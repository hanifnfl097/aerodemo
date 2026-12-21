package com.aerodemo.roster.rules;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * R09: every leg of an assignment falls on a date (calendar zone, by departure) covered by a type
 * rating of the pairing's aircraft type. The first uncovered date is reported.
 */
public final class QualificationRule implements Rule {

  @Override
  public String id() {
    return "R09";
  }

  @Override
  public List<Violation> evaluate(RuleInput input) {
    List<Violation> violations = new ArrayList<>();
    for (Crew crew : input.crewToEvaluate()) {
      CrewSchedule schedule = input.scheduleOf(crew);
      for (CrewSchedule.Item item : schedule.items()) {
        Pairing pairing = item.pairing();
        for (Leg leg : pairing.legs()) {
          LocalDate date = leg.departure().atZone(input.zone()).toLocalDate();
          boolean covered =
              crew.qualifications().stream()
                  .anyMatch(q -> q.covers(pairing.aircraftTypeId(), date));
          if (!covered) {
            violations.add(
                ViolationBuilder.of("QUALIFICATION_MISSING", Severity.ERROR, id())
                    .crew(crew)
                    .item(item)
                    .window(pairing.spanStart(), pairing.spanEnd())
                    .param("aircraft", pairing.aircraftTypeCode())
                    .param("date", Fmt.date(date))
                    .param("pairing", pairing.code())
                    .build());
            break;
          }
        }
      }
    }
    return violations;
  }
}
