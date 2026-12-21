package com.aerodemo.roster.rules;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * R14: a slot number never exceeds its position's required count (ERROR, per assignment of the
 * evaluated crew); with an empty crew scope, every pairing short of its complement gets one warning
 * per position (no crew member).
 */
public final class ComplementRule implements Rule {

  @Override
  public String id() {
    return "R14";
  }

  @Override
  public List<Violation> evaluate(RuleInput input) {
    RosterSnapshot snapshot = input.snapshot();
    List<Violation> violations = new ArrayList<>();
    for (Crew crew : input.crewToEvaluate()) {
      CrewSchedule schedule = input.scheduleOf(crew);
      for (CrewSchedule.Item item : schedule.items()) {
        Assignment assignment = item.assignment();
        int required = snapshot.required(item.pairing(), assignment.position());
        if (assignment.slotNo() > required) {
          violations.add(
              ViolationBuilder.of("SLOT_OUT_OF_RANGE", Severity.ERROR, id())
                  .crew(crew)
                  .item(item)
                  .window(item.pairing().spanStart(), item.pairing().spanEnd())
                  .numbers(assignment.slotNo(), required, "SLOTS")
                  .param("slotNo", String.valueOf(assignment.slotNo()))
                  .param("position", Fmt.position(assignment.position()))
                  .param("pairing", item.pairing().code())
                  .param("required", String.valueOf(required))
                  .build());
        }
      }
    }
    if (input.crewScope().isEmpty()) {
      List<Pairing> pairings =
          snapshot.pairings().values().stream()
              .sorted(Comparator.comparing(Pairing::spanStart).thenComparing(Pairing::code))
              .toList();
      for (Pairing pairing : pairings) {
        Map<Position, Integer> complement =
            snapshot.complementByAircraftType().getOrDefault(pairing.aircraftTypeId(), Map.of());
        for (Position position : Position.values()) {
          int required = complement.getOrDefault(position, 0);
          long assigned =
              snapshot.assignments().stream()
                  .filter(a -> a.pairingId().equals(pairing.id()) && a.position() == position)
                  .count();
          if (assigned < required) {
            violations.add(
                ViolationBuilder.of("COMPLEMENT_INCOMPLETE", Severity.WARNING, id())
                    .pairing(pairing.id())
                    .window(pairing.spanStart(), pairing.spanEnd())
                    .numbers(assigned, required, "CREW")
                    .param("pairing", pairing.code())
                    .param("assigned", String.valueOf(assigned))
                    .param("required", String.valueOf(required))
                    .param("position", Fmt.position(position))
                    .build());
          }
        }
      }
    }
    return violations;
  }
}
