package com.aerodemo.roster.rules;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * R11: an absence covers {@code [startDate 00:00, endDate + 1 day 00:00)} in the calendar zone; an
 * assigned pairing's span must not intersect it.
 */
public final class AbsenceRule implements Rule {

  @Override
  public String id() {
    return "R11";
  }

  @Override
  public List<Violation> evaluate(RuleInput input) {
    List<Violation> violations = new ArrayList<>();
    for (Crew crew : input.crewToEvaluate()) {
      CrewSchedule schedule = input.scheduleOf(crew);
      for (CrewSchedule.Item item : schedule.items()) {
        Pairing pairing = item.pairing();
        for (Absence absence : crew.absences()) {
          Instant from = absence.startDate().atStartOfDay(input.zone()).toInstant();
          Instant to = absence.endDate().plusDays(1).atStartOfDay(input.zone()).toInstant();
          if (from.isBefore(pairing.spanEnd()) && pairing.spanStart().isBefore(to)) {
            violations.add(
                ViolationBuilder.of("ABSENCE_CONFLICT", Severity.ERROR, id())
                    .crew(crew)
                    .item(item)
                    .window(from, to)
                    .param("absenceType", Fmt.absence(absence.type()))
                    .param("from", Fmt.date(absence.startDate()))
                    .param("to", Fmt.date(absence.endDate()))
                    .param("pairing", pairing.code())
                    .build());
          }
        }
      }
    }
    return violations;
  }
}
