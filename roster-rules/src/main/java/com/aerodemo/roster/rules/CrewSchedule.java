package com.aerodemo.roster.rules;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Everything one crew member is assigned to, in a fixed order: assignments by pairing start, then
 * pairing code; duties by report time; legs by departure. Order does not depend on the order of the
 * snapshot's assignment list (property 1 of PRD 20).
 */
public record CrewSchedule(Crew crew, List<Item> items, List<Duty> duties, List<Leg> legs) {

  /** One assignment with its pairing. */
  public record Item(Assignment assignment, Pairing pairing) {}

  /** A leg of the crew member with the assignment that brings it. */
  public record AssignedLeg(Leg leg, Item item) {}

  public static CrewSchedule of(Crew crew, RosterSnapshot snapshot, DutyOffsets offsets) {
    List<Item> items = new ArrayList<>();
    for (Assignment assignment : snapshot.assignments()) {
      if (assignment.crewId().equals(crew.id())) {
        Pairing pairing = snapshot.pairings().get(assignment.pairingId());
        if (pairing != null) {
          items.add(new Item(assignment, pairing));
        }
      }
    }
    items.sort(
        Comparator.comparing((Item i) -> i.pairing().spanStart())
            .thenComparing(i -> i.pairing().code())
            .thenComparing(i -> i.assignment().position())
            .thenComparingInt(i -> i.assignment().slotNo()));
    List<Duty> duties = new ArrayList<>();
    List<Leg> legs = new ArrayList<>();
    for (Item item : items) {
      duties.addAll(
          DutyCalculator.duties(item.pairing(), crew.roleGroup(), offsets, item.assignment().id()));
      legs.addAll(item.pairing().legs());
    }
    duties.sort(
        Comparator.comparing(Duty::report)
            .thenComparing(Duty::release)
            .thenComparing(d -> d.pairingId().toString()));
    legs.sort(Comparator.comparing(Leg::departure).thenComparing(Leg::arrival));
    return new CrewSchedule(crew, List.copyOf(items), List.copyOf(duties), List.copyOf(legs));
  }

  /** The assignment item holding a pairing. */
  public Item itemOf(UUID pairingId) {
    return items.stream().filter(i -> i.pairing().id().equals(pairingId)).findFirst().orElseThrow();
  }

  /** Items whose pairing has a leg overlapping {@code [from, to)}. */
  public List<Item> itemsFlyingIn(java.time.Instant from, java.time.Instant to) {
    return items.stream()
        .filter(
            i ->
                i.pairing().legs().stream()
                    .anyMatch(l -> l.departure().isBefore(to) && l.arrival().isAfter(from)))
        .toList();
  }

  public CrewSchedule {
    Objects.requireNonNull(crew, "crew");
  }
}
