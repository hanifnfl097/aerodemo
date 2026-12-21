package com.aerodemo.roster.rules;

import java.util.ArrayList;
import java.util.List;

/**
 * R13: an assigned crew member is active (ERROR, once per crew member), holds the assignment's
 * position (ERROR) and shares the pairing's base (WARNING).
 */
public final class EligibilityRule implements Rule {

  @Override
  public String id() {
    return "R13";
  }

  @Override
  public List<Violation> evaluate(RuleInput input) {
    List<Violation> violations = new ArrayList<>();
    for (Crew crew : input.crewToEvaluate()) {
      CrewSchedule schedule = input.scheduleOf(crew);
      if (schedule.items().isEmpty()) {
        continue;
      }
      if (!crew.active()) {
        violations.add(
            ViolationBuilder.of("CREW_INACTIVE", Severity.ERROR, id())
                .crew(crew)
                .items(schedule.items())
                .window(
                    schedule.items().getFirst().pairing().spanStart(),
                    schedule.items().stream()
                        .map(i -> i.pairing().spanEnd())
                        .max(java.time.Instant::compareTo)
                        .orElseThrow())
                .build());
      }
      for (CrewSchedule.Item item : schedule.items()) {
        Pairing pairing = item.pairing();
        if (item.assignment().position() != crew.position()) {
          violations.add(
              ViolationBuilder.of("POSITION_MISMATCH", Severity.ERROR, id())
                  .crew(crew)
                  .item(item)
                  .window(pairing.spanStart(), pairing.spanEnd())
                  .param("crewPosition", Fmt.position(crew.position()))
                  .param("position", Fmt.position(item.assignment().position()))
                  .build());
        }
        if (crew.baseAirportId() != null && !crew.baseAirportId().equals(pairing.baseAirportId())) {
          violations.add(
              ViolationBuilder.of("BASE_MISMATCH", Severity.WARNING, id())
                  .crew(crew)
                  .item(item)
                  .window(pairing.spanStart(), pairing.spanEnd())
                  .param("crewBase", input.snapshot().airportCode(crew.baseAirportId()))
                  .param("pairing", pairing.code())
                  .param("pairingBase", input.snapshot().airportCode(pairing.baseAirportId()))
                  .build());
        }
      }
    }
    return violations;
  }
}
