package com.aerodemo.roster.api.validation;

import com.aerodemo.roster.api.common.metrics.RosterMetrics;
import com.aerodemo.roster.api.common.metrics.RosterMetrics.ValidationScope;
import com.aerodemo.roster.persistence.rules.RuleInputLoader;
import com.aerodemo.roster.persistence.rules.RuleSettings;
import com.aerodemo.roster.rules.Assignment;
import com.aerodemo.roster.rules.Crew;
import com.aerodemo.roster.rules.FlightTimeLimits;
import com.aerodemo.roster.rules.Pairing;
import com.aerodemo.roster.rules.Position;
import com.aerodemo.roster.rules.RosterSnapshot;
import com.aerodemo.roster.rules.RuleInput;
import com.aerodemo.roster.rules.Violation;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The rule engine behind {@link RuleValidationPort}: load the snapshot (PRD 9 "Pemuat input"),
 * apply the proposed change in memory, validate the crew scope. Runs inside the caller's
 * transaction, so it sees what the request has flushed so far.
 */
@Component
class EngineRuleValidation implements RuleValidationPort {

  private final RuleInputLoader loader;
  private final RuleSettings settings;
  private final RosterMetrics metrics;

  EngineRuleValidation(RuleInputLoader loader, RuleSettings settings, RosterMetrics metrics) {
    this.loader = loader;
    this.settings = settings;
    this.metrics = metrics;
  }

  @Override
  public List<Violation> validate(
      UUID periodId,
      List<ProposedAssignment> proposed,
      Collection<UUID> removedAssignmentIds,
      Collection<UUID> crewScope) {
    return metrics.validation(
        ValidationScope.CREW,
        () -> validateChange(periodId, proposed, removedAssignmentIds, crewScope));
  }

  @Override
  public List<Violation> validateSwap(
      UUID periodId, List<ProposedAssignment> proposed, Collection<UUID> crewScope) {
    return metrics.validation(
        ValidationScope.SWAP, () -> validateChange(periodId, proposed, List.of(), crewScope));
  }

  private List<Violation> validateChange(
      UUID periodId,
      List<ProposedAssignment> proposed,
      Collection<UUID> removedAssignmentIds,
      Collection<UUID> crewScope) {
    Set<UUID> scope = Set.copyOf(crewScope);
    Set<UUID> extraPairings = new HashSet<>();
    proposed.forEach(p -> extraPairings.add(p.pairingId()));
    RosterSnapshot snapshot = loader.load(periodId, scope, extraPairings, settings.zone());
    List<UUID> removed = new ArrayList<>(removedAssignmentIds);
    proposed.stream()
        .map(ProposedAssignment::assignmentId)
        .filter(java.util.Objects::nonNull)
        .forEach(removed::add);
    RosterSnapshot changed =
        snapshot.with(proposed.stream().map(EngineRuleValidation::toRules).toList(), removed);
    return settings
        .engine()
        .validate(changed, settings.config(), settings.zone(), scope)
        .violations();
  }

  @Override
  public List<Violation> validatePeriod(UUID periodId) {
    return metrics.validation(
        ValidationScope.PERIOD,
        () -> {
          RosterSnapshot snapshot = loader.load(periodId, Set.of(), Set.of(), settings.zone());
          return settings
              .engine()
              .validate(snapshot, settings.config(), settings.zone(), Set.of())
              .violations();
        });
  }

  @Override
  public List<CandidateCheck> candidates(
      UUID periodId,
      UUID pairingId,
      Position position,
      int slotNo,
      UUID replacedAssignmentId,
      List<UUID> crewIds) {
    if (crewIds.isEmpty()) {
      return List.of();
    }
    RosterSnapshot snapshot =
        loader.load(periodId, Set.copyOf(crewIds), Set.of(pairingId), settings.zone());
    Pairing pairing = snapshot.pairings().get(pairingId);
    // Same as validate() for an update: the replaced assignment leaves the snapshot.
    List<UUID> replaced = replacedAssignmentId == null ? List.of() : List.of(replacedAssignmentId);
    List<CandidateCheck> checks = new ArrayList<>(crewIds.size());
    for (UUID crewId : crewIds) {
      Set<UUID> scope = Set.of(crewId);
      RosterSnapshot changed =
          snapshot.with(
              List.of(new Assignment(replacedAssignmentId, pairingId, crewId, position, slotNo)),
              replaced);
      List<Violation> violations =
          settings
              .engine()
              .validate(changed, settings.config(), settings.zone(), scope)
              .violations();
      Crew crew = changed.crew().get(crewId);
      List<FlightTimeLimits.Usage> usages =
          crew == null || pairing == null
              ? List.of()
              : FlightTimeLimits.at(
                  crew,
                  new RuleInput(changed, settings.config(), settings.zone(), scope)
                      .scheduleOf(crew)
                      .legs(),
                  settings.config(),
                  settings.zone(),
                  pairing.spanEnd());
      checks.add(new CandidateCheck(crewId, violations, usages));
    }
    return checks;
  }

  private static Assignment toRules(ProposedAssignment p) {
    return new Assignment(
        p.assignmentId(), p.pairingId(), p.crewMemberId(), p.position(), p.slotNo());
  }
}
