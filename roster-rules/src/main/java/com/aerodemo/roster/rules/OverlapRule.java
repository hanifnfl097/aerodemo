package com.aerodemo.roster.rules;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * R12: in start order, an assignment starting before the furthest end seen so far overlaps the
 * assignment holding that end. Spans that only touch do not overlap.
 */
public final class OverlapRule implements Rule {

  @Override
  public String id() {
    return "R12";
  }

  @Override
  public List<Violation> evaluate(RuleInput input) {
    List<Violation> violations = new ArrayList<>();
    for (Crew crew : input.crewToEvaluate()) {
      CrewSchedule schedule = input.scheduleOf(crew);
      CrewSchedule.Item furthest = null;
      for (CrewSchedule.Item item : schedule.items()) {
        Pairing pairing = item.pairing();
        if (furthest != null && pairing.spanStart().isBefore(furthest.pairing().spanEnd())) {
          Instant end =
              pairing.spanEnd().isBefore(furthest.pairing().spanEnd())
                  ? pairing.spanEnd()
                  : furthest.pairing().spanEnd();
          violations.add(
              ViolationBuilder.of("ASSIGNMENT_OVERLAP", Severity.ERROR, id())
                  .crew(crew)
                  .item(furthest)
                  .item(item)
                  .window(pairing.spanStart(), end)
                  .param("pairing", pairing.code())
                  .param("otherPairing", furthest.pairing().code())
                  .build());
        }
        if (furthest == null || pairing.spanEnd().isAfter(furthest.pairing().spanEnd())) {
          furthest = item;
        }
      }
    }
    return violations;
  }
}
