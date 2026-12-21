package com.aerodemo.roster.rules;

import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** What a rule sees (PRD 9). An empty {@code crewScope} means every crew member in the snapshot. */
public record RuleInput(
    RosterSnapshot snapshot, RulesConfig config, ZoneId zone, Set<UUID> crewScope) {

  public RuleInput {
    Objects.requireNonNull(snapshot, "snapshot");
    Objects.requireNonNull(config, "config");
    Objects.requireNonNull(zone, "zone");
    crewScope = crewScope == null ? Set.of() : Set.copyOf(crewScope);
  }

  /** Crew members to evaluate, in employee number order. */
  public List<Crew> crewToEvaluate() {
    return snapshot.crew().values().stream()
        .filter(c -> crewScope.isEmpty() || crewScope.contains(c.id()))
        .sorted(java.util.Comparator.comparing(Crew::employeeNo))
        .toList();
  }

  /** Assignments, pairings and duties of one crew member. */
  public CrewSchedule scheduleOf(Crew crew) {
    return CrewSchedule.of(crew, snapshot, config.duty());
  }
}
