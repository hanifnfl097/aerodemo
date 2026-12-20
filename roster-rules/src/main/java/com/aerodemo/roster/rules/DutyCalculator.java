package com.aerodemo.roster.rules;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Splits a pairing into duties (PRD 9 "Perhitungan Duty"): legs grouped by duty number; report =
 * first departure minus the group's report offset; release = last arrival plus the release offset;
 * flight time = sum of block times. Duties come back in report order.
 */
public final class DutyCalculator {

  private DutyCalculator() {}

  public static List<Duty> duties(
      Pairing pairing, RoleGroup group, DutyOffsets offsets, UUID assignmentId) {
    Map<Integer, List<Leg>> byDuty = new TreeMap<>();
    for (Leg leg : pairing.legs()) {
      byDuty.computeIfAbsent(leg.dutyNo(), d -> new ArrayList<>()).add(leg);
    }
    List<Duty> duties = new ArrayList<>(byDuty.size());
    byDuty.forEach(
        (dutyNo, legs) -> {
          Duration flightTime = Duration.ZERO;
          for (Leg leg : legs) {
            flightTime = flightTime.plus(Duration.between(leg.departure(), leg.arrival()));
          }
          duties.add(
              new Duty(
                  assignmentId,
                  pairing.id(),
                  dutyNo,
                  legs.getFirst().departure().minus(offsets.reportOffset(group)),
                  legs.getLast().arrival().plus(offsets.release()),
                  flightTime,
                  legs));
        });
    duties.sort(java.util.Comparator.comparing(Duty::report));
    return List.copyOf(duties);
  }
}
