package com.aerodemo.roster.rules;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Rest between consecutive duties of one crew member (PRD 6 "Istirahat"), shared by R06 and R07. A
 * pair whose duties come from two different pairings that overlap in time is left out: that is
 * R12's finding, and its "rest" would be meaningless.
 */
record RestPeriods(List<Rest> rests) {

  /** Rest from {@code previous}'s release to {@code next}'s report; index of {@code previous}. */
  record Rest(int index, Duty previous, Duty next, Duration length, boolean evaluated) {}

  static RestPeriods of(CrewSchedule schedule) {
    List<Duty> duties = schedule.duties();
    List<Rest> rests = new ArrayList<>();
    for (int i = 0; i + 1 < duties.size(); i++) {
      Duty previous = duties.get(i);
      Duty next = duties.get(i + 1);
      boolean evaluated =
          previous.pairingId().equals(next.pairingId())
              || !pairingsOverlap(schedule, previous, next);
      rests.add(
          new Rest(
              i, previous, next, Duration.between(previous.release(), next.report()), evaluated));
    }
    return new RestPeriods(List.copyOf(rests));
  }

  private static boolean pairingsOverlap(CrewSchedule schedule, Duty a, Duty b) {
    Pairing first = schedule.itemOf(a.pairingId()).pairing();
    Pairing second = schedule.itemOf(b.pairingId()).pairing();
    return first.spanStart().isBefore(second.spanEnd())
        && second.spanStart().isBefore(first.spanEnd());
  }

  static ViolationBuilder withDuties(ViolationBuilder builder, CrewSchedule schedule, Rest rest) {
    builder.item(schedule.itemOf(rest.previous().pairingId()));
    builder.item(schedule.itemOf(rest.next().pairingId()));
    return builder.window(rest.previous().release(), rest.next().report());
  }
}
