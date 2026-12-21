package com.aerodemo.roster.rules;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Immutable picture of a roster (PRD 9): crew, pairings, assignments and the complement of each
 * aircraft type. {@code airportCodes} maps airport ids to IATA codes for messages (BASE_MISMATCH).
 */
public record RosterSnapshot(
    Map<UUID, Crew> crew,
    Map<UUID, Pairing> pairings,
    List<Assignment> assignments,
    Map<UUID, Map<Position, Integer>> complementByAircraftType,
    Map<UUID, String> airportCodes) {

  public RosterSnapshot {
    crew = Map.copyOf(crew);
    pairings = Map.copyOf(pairings);
    assignments = List.copyOf(assignments);
    complementByAircraftType =
        complementByAircraftType.entrySet().stream()
            .collect(
                java.util.stream.Collectors.toUnmodifiableMap(
                    Map.Entry::getKey, e -> Map.copyOf(e.getValue())));
    airportCodes = airportCodes == null ? Map.of() : Map.copyOf(airportCodes);
  }

  /** A new snapshot without the removed assignments and with the added ones. */
  public RosterSnapshot with(Collection<Assignment> added, Collection<UUID> removedAssignmentIds) {
    Set<UUID> removed = new HashSet<>(removedAssignmentIds);
    List<Assignment> next = new ArrayList<>(assignments.size() + added.size());
    for (Assignment assignment : assignments) {
      if (assignment.id() == null || !removed.contains(assignment.id())) {
        next.add(assignment);
      }
    }
    next.addAll(added);
    return new RosterSnapshot(crew, pairings, next, complementByAircraftType, airportCodes);
  }

  /** Required count of a position on the pairing's aircraft type; 0 when not in the complement. */
  public int required(Pairing pairing, Position position) {
    return complementByAircraftType
        .getOrDefault(pairing.aircraftTypeId(), Map.of())
        .getOrDefault(position, 0);
  }

  public String airportCode(UUID airportId) {
    return airportCodes.getOrDefault(airportId, String.valueOf(airportId));
  }
}
