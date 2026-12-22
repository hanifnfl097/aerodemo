package com.aerodemo.roster.solver.model;

import com.aerodemo.roster.rules.RosterSnapshot;
import com.aerodemo.roster.rules.RuleEngine;
import com.aerodemo.roster.rules.RulesConfig;
import java.time.ZoneId;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * What one solver run works on (PRD 17.2).
 *
 * @param snapshot the period as {@code RuleInputLoader.load} returns it: crew, the period's active
 *     pairings, and every assignment of the load window, locked or not
 * @param pairingsToFill active pairings of the period whose empty slots the solver fills
 * @param releasedAssignmentIds assignments the run may replace: the period's SOLVER assignments
 *     when {@code lockExisting} is false, otherwise empty
 */
public record SolverInput(
    RosterSnapshot snapshot,
    Set<UUID> pairingsToFill,
    Set<UUID> releasedAssignmentIds,
    RulesConfig config,
    ZoneId zone,
    RuleEngine engine) {

  public SolverInput {
    Objects.requireNonNull(snapshot, "snapshot");
    pairingsToFill = Set.copyOf(pairingsToFill);
    releasedAssignmentIds = Set.copyOf(releasedAssignmentIds);
    Objects.requireNonNull(config, "config");
    Objects.requireNonNull(zone, "zone");
    Objects.requireNonNull(engine, "engine");
  }
}
