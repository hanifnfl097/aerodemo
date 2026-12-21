package com.aerodemo.roster.rules.testing;

import com.aerodemo.roster.rules.Assignment;
import com.aerodemo.roster.rules.Crew;
import com.aerodemo.roster.rules.Pairing;
import com.aerodemo.roster.rules.Position;
import com.aerodemo.roster.rules.RosterSnapshot;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A snapshot with the A320 complement of PRD 19 (1, 1, 1, 3) and CGK/SUB airport codes. */
public final class SnapshotBuilder {

  private final Map<UUID, Crew> crew = new LinkedHashMap<>();
  private final Map<UUID, Pairing> pairings = new LinkedHashMap<>();
  private final List<Assignment> assignments = new ArrayList<>();

  public static SnapshotBuilder snapshot() {
    return new SnapshotBuilder();
  }

  public SnapshotBuilder crew(Crew... members) {
    for (Crew member : members) {
      crew.put(member.id(), member);
    }
    return this;
  }

  public SnapshotBuilder pairing(Pairing... items) {
    for (Pairing pairing : items) {
      pairings.put(pairing.id(), pairing);
    }
    return this;
  }

  /** Assigns the crew member to the pairing on their own position, slot 1. */
  public SnapshotBuilder assign(Crew member, Pairing... items) {
    for (Pairing pairing : items) {
      assign(member, pairing, member.position(), 1);
    }
    return this;
  }

  public SnapshotBuilder assign(Crew member, Pairing pairing, Position position, int slotNo) {
    crew(member);
    pairing(pairing);
    assignments.add(
        new Assignment(assignmentId(member, pairing), pairing.id(), member.id(), position, slotNo));
    return this;
  }

  /** Stable id of the stored assignment of a crew member on a pairing. */
  public static UUID assignmentId(Crew member, Pairing pairing) {
    return Ids.of("assignment-" + member.employeeNo() + "-" + pairing.code());
  }

  public RosterSnapshot build() {
    Map<Position, Integer> a320 = new EnumMap<>(Position.class);
    a320.put(Position.CAPTAIN, 1);
    a320.put(Position.FIRST_OFFICER, 1);
    a320.put(Position.PURSER, 1);
    a320.put(Position.FLIGHT_ATTENDANT, 3);
    return new RosterSnapshot(
        crew,
        pairings,
        assignments,
        Map.of(Ids.A320, a320),
        Map.of(Ids.CGK, "CGK", Ids.SUB, "SUB"));
  }
}
