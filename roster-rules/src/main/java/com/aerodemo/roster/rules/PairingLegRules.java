package com.aerodemo.roster.rules;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Leg composition rules of PRD 7.4, checked when a pairing is created or its legs are replaced.
 * Structural checks (numbering, ordering) come first; rules 1 to 5 follow the PRD numbering. Rule 6
 * (no leg change on a published pairing with assignments) is a period-state check made by the API.
 */
public final class PairingLegRules {

  private PairingLegRules() {}

  /**
   * @param minTurnaround {@code roster.pairing.min-turnaround}, gap between legs of one duty
   * @param minLayoverGap {@code roster.pairing.min-layover-gap}, gap between duties (ADR 0002)
   */
  public record Limits(Duration minTurnaround, Duration minLayoverGap) {
    public Limits {
      Objects.requireNonNull(minTurnaround, "minTurnaround");
      Objects.requireNonNull(minLayoverGap, "minLayoverGap");
    }
  }

  /** A leg as requested, before it is stored. Airports are codes or ids, compared as strings. */
  public record LegDraft(
      int legNo,
      int dutyNo,
      String origin,
      String destination,
      UUID aircraftTypeId,
      Instant departure,
      Instant arrival) {}

  /** What is wrong, in report order; {@link #rule()} is the PRD 7.4 number, 0 for structure. */
  public enum IssueCode {
    LEGS_MISSING(0),
    LEG_NUMBERS_NOT_SEQUENTIAL(0),
    DUTY_NUMBERS_INVALID(0),
    LEGS_NOT_CHRONOLOGICAL(0),
    AIRPORT_CHAIN_BROKEN(1),
    NOT_STARTING_AT_BASE(2),
    NOT_ENDING_AT_BASE(2),
    AIRCRAFT_TYPE_MISMATCH(3),
    TURNAROUND_TOO_SHORT(4),
    LAYOVER_TOO_SHORT(5);

    private final int rule;

    IssueCode(int rule) {
      this.rule = rule;
    }

    public int rule() {
      return rule;
    }
  }

  /** One issue on the leg with number {@code legNo} (0 when it concerns no single leg). */
  public record Issue(IssueCode code, int legNo) {}

  public static List<Issue> check(
      String baseAirport, UUID aircraftTypeId, List<LegDraft> legs, Limits limits) {
    if (legs.isEmpty()) {
      return List.of(new Issue(IssueCode.LEGS_MISSING, 0));
    }
    List<LegDraft> sorted = legs.stream().sorted(Comparator.comparingInt(LegDraft::legNo)).toList();
    List<Issue> issues = new ArrayList<>();

    for (int i = 0; i < sorted.size(); i++) {
      LegDraft leg = sorted.get(i);
      if (leg.legNo() != i + 1) {
        issues.add(new Issue(IssueCode.LEG_NUMBERS_NOT_SEQUENTIAL, leg.legNo()));
        break;
      }
    }

    LegDraft first = sorted.getFirst();
    LegDraft last = sorted.getLast();
    if (first.dutyNo() != 1) {
      issues.add(new Issue(IssueCode.DUTY_NUMBERS_INVALID, first.legNo()));
    }
    if (!Objects.equals(first.origin(), baseAirport)) {
      issues.add(new Issue(IssueCode.NOT_STARTING_AT_BASE, first.legNo()));
    }
    if (!Objects.equals(last.destination(), baseAirport)) {
      issues.add(new Issue(IssueCode.NOT_ENDING_AT_BASE, last.legNo()));
    }

    for (int i = 0; i < sorted.size(); i++) {
      LegDraft leg = sorted.get(i);
      if (!Objects.equals(leg.aircraftTypeId(), aircraftTypeId)) {
        issues.add(new Issue(IssueCode.AIRCRAFT_TYPE_MISMATCH, leg.legNo()));
      }
      if (i == 0) {
        continue;
      }
      LegDraft previous = sorted.get(i - 1);
      int step = leg.dutyNo() - previous.dutyNo();
      if (step < 0 || step > 1) {
        issues.add(new Issue(IssueCode.DUTY_NUMBERS_INVALID, leg.legNo()));
      }
      if (!Objects.equals(previous.destination(), leg.origin())) {
        issues.add(new Issue(IssueCode.AIRPORT_CHAIN_BROKEN, leg.legNo()));
      }
      Duration gap = Duration.between(previous.arrival(), leg.departure());
      if (gap.isNegative()) {
        issues.add(new Issue(IssueCode.LEGS_NOT_CHRONOLOGICAL, leg.legNo()));
      } else if (step == 0 && gap.compareTo(limits.minTurnaround()) < 0) {
        issues.add(new Issue(IssueCode.TURNAROUND_TOO_SHORT, leg.legNo()));
      } else if (step != 0 && gap.compareTo(limits.minLayoverGap()) < 0) {
        issues.add(new Issue(IssueCode.LAYOVER_TOO_SHORT, leg.legNo()));
      }
    }

    issues.sort(
        Comparator.comparingInt(Issue::legNo)
            .thenComparing(Issue::code, Comparator.naturalOrder()));
    return List.copyOf(issues);
  }
}
