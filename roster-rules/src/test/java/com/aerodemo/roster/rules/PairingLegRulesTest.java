package com.aerodemo.roster.rules;

import static org.assertj.core.api.Assertions.assertThat;

import com.aerodemo.roster.rules.PairingLegRules.Issue;
import com.aerodemo.roster.rules.PairingLegRules.IssueCode;
import com.aerodemo.roster.rules.PairingLegRules.LegDraft;
import com.aerodemo.roster.rules.PairingLegRules.Limits;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** PRD 7.4: leg composition rules checked when a pairing is created or its legs change. */
class PairingLegRulesTest {

  private static final ZoneId WIB = ZoneId.of("Asia/Jakarta");
  private static final UUID A320 = UUID.randomUUID();
  private static final UUID B737 = UUID.randomUUID();
  private static final Limits LIMITS = new Limits(Duration.ofMinutes(30), Duration.ofHours(10));

  private static Instant wib(int day, int hour, int minute) {
    return LocalDateTime.of(2027, 1, day, hour, minute).atZone(WIB).toInstant();
  }

  private static LegDraft leg(
      int legNo, int dutyNo, String from, String to, Instant departure, Instant arrival) {
    return new LegDraft(legNo, dutyNo, from, to, A320, departure, arrival);
  }

  /** Valid overnight pairing: CGK-SUB-CGK, layover at DPS, DPS-CGK next morning. */
  private static List<LegDraft> validOvernight() {
    return new ArrayList<>(
        List.of(
            leg(1, 1, "CGK", "SUB", wib(5, 7, 0), wib(5, 8, 30)),
            leg(2, 1, "SUB", "CGK", wib(5, 9, 0), wib(5, 10, 30)),
            leg(3, 1, "CGK", "DPS", wib(5, 11, 0), wib(5, 13, 0)),
            leg(4, 2, "DPS", "CGK", wib(5, 23, 0), wib(6, 1, 0))));
  }

  private static List<IssueCode> codes(List<Issue> issues) {
    return issues.stream().map(Issue::code).toList();
  }

  @Test
  void validPairingHasNoIssues() {
    assertThat(PairingLegRules.check("CGK", A320, validOvernight(), LIMITS)).isEmpty();
  }

  @Test
  void legsGivenOutOfOrderAreCheckedInLegNumberOrder() {
    List<LegDraft> legs = validOvernight();
    java.util.Collections.reverse(legs);

    assertThat(PairingLegRules.check("CGK", A320, legs, LIMITS)).isEmpty();
  }

  @Test
  void rule1BrokenAirportChain() {
    List<LegDraft> legs = validOvernight();
    legs.set(1, leg(2, 1, "JOG", "CGK", wib(5, 9, 0), wib(5, 10, 30)));

    List<Issue> issues = PairingLegRules.check("CGK", A320, legs, LIMITS);

    assertThat(issues).containsExactly(new Issue(IssueCode.AIRPORT_CHAIN_BROKEN, 2));
    assertThat(IssueCode.AIRPORT_CHAIN_BROKEN.rule()).isEqualTo(1);
  }

  @Test
  void rule2FirstLegMustLeaveFromBase() {
    List<LegDraft> legs =
        List.of(
            leg(1, 1, "SUB", "CGK", wib(5, 7, 0), wib(5, 8, 30)),
            leg(2, 1, "CGK", "CGK2", wib(5, 9, 0), wib(5, 10, 0)));

    assertThat(codes(PairingLegRules.check("CGK", A320, legs, LIMITS)))
        .containsExactly(IssueCode.NOT_STARTING_AT_BASE, IssueCode.NOT_ENDING_AT_BASE);
    assertThat(IssueCode.NOT_STARTING_AT_BASE.rule()).isEqualTo(2);
    assertThat(IssueCode.NOT_ENDING_AT_BASE.rule()).isEqualTo(2);
  }

  @Test
  void rule2LastLegMustArriveAtBase() {
    List<LegDraft> legs = validOvernight().subList(0, 3);

    assertThat(PairingLegRules.check("CGK", A320, legs, LIMITS))
        .containsExactly(new Issue(IssueCode.NOT_ENDING_AT_BASE, 3));
  }

  @Test
  void rule3EveryLegFliesThePairingAircraftType() {
    List<LegDraft> legs = validOvernight();
    legs.set(2, new LegDraft(3, 1, "CGK", "DPS", B737, wib(5, 11, 0), wib(5, 13, 0)));

    assertThat(PairingLegRules.check("CGK", A320, legs, LIMITS))
        .containsExactly(new Issue(IssueCode.AIRCRAFT_TYPE_MISMATCH, 3));
    assertThat(IssueCode.AIRCRAFT_TYPE_MISMATCH.rule()).isEqualTo(3);
  }

  @Test
  void rule4TurnaroundOfExactlyTheMinimumPasses() {
    // validOvernight has 30-minute turnarounds inside duty 1.
    assertThat(PairingLegRules.check("CGK", A320, validOvernight(), LIMITS)).isEmpty();
  }

  @Test
  void rule4TurnaroundOneMinuteShortFails() {
    List<LegDraft> legs = validOvernight();
    legs.set(1, leg(2, 1, "SUB", "CGK", wib(5, 8, 59), wib(5, 10, 30)));

    assertThat(PairingLegRules.check("CGK", A320, legs, LIMITS))
        .containsExactly(new Issue(IssueCode.TURNAROUND_TOO_SHORT, 2));
    assertThat(IssueCode.TURNAROUND_TOO_SHORT.rule()).isEqualTo(4);
  }

  @Test
  void rule5LayoverOfExactlyTenHoursPasses() {
    List<LegDraft> legs = validOvernight();
    legs.set(3, leg(4, 2, "DPS", "CGK", wib(5, 23, 0), wib(6, 1, 0)));

    assertThat(PairingLegRules.check("CGK", A320, legs, LIMITS)).isEmpty();
  }

  @Test
  void rule5LayoverOneMinuteShortFails() {
    List<LegDraft> legs = validOvernight();
    legs.set(3, leg(4, 2, "DPS", "CGK", wib(5, 22, 59), wib(6, 1, 0)));

    assertThat(PairingLegRules.check("CGK", A320, legs, LIMITS))
        .containsExactly(new Issue(IssueCode.LAYOVER_TOO_SHORT, 4));
    assertThat(IssueCode.LAYOVER_TOO_SHORT.rule()).isEqualTo(5);
  }

  @Test
  void legNumbersMustRunFromOneWithoutGaps() {
    List<LegDraft> legs = validOvernight();
    legs.set(3, leg(5, 2, "DPS", "CGK", wib(5, 23, 0), wib(6, 1, 0)));

    assertThat(PairingLegRules.check("CGK", A320, legs, LIMITS))
        .containsExactly(new Issue(IssueCode.LEG_NUMBERS_NOT_SEQUENTIAL, 5));
    assertThat(IssueCode.LEG_NUMBERS_NOT_SEQUENTIAL.rule()).isZero();
  }

  @Test
  void duplicateLegNumbersAreNotSequential() {
    List<LegDraft> legs = validOvernight();
    legs.set(3, leg(3, 2, "DPS", "CGK", wib(5, 23, 0), wib(6, 1, 0)));

    assertThat(codes(PairingLegRules.check("CGK", A320, legs, LIMITS)))
        .contains(IssueCode.LEG_NUMBERS_NOT_SEQUENTIAL);
  }

  @Test
  void dutyNumbersMustStartAtOne() {
    List<LegDraft> legs =
        List.of(
            leg(1, 2, "CGK", "SUB", wib(5, 7, 0), wib(5, 8, 30)),
            leg(2, 2, "SUB", "CGK", wib(5, 9, 0), wib(5, 10, 30)));

    assertThat(PairingLegRules.check("CGK", A320, legs, LIMITS))
        .containsExactly(new Issue(IssueCode.DUTY_NUMBERS_INVALID, 1));
  }

  @Test
  void dutyNumbersMustNotDecreaseOrSkip() {
    List<LegDraft> decreasing = validOvernight();
    decreasing.set(1, leg(2, 2, "SUB", "CGK", wib(5, 19, 0), wib(5, 20, 30)));
    decreasing.set(2, leg(3, 1, "CGK", "DPS", wib(6, 7, 0), wib(6, 9, 0)));
    decreasing.set(3, leg(4, 1, "DPS", "CGK", wib(6, 9, 30), wib(6, 11, 30)));

    assertThat(codes(PairingLegRules.check("CGK", A320, decreasing, LIMITS)))
        .contains(IssueCode.DUTY_NUMBERS_INVALID);

    List<LegDraft> skipping = validOvernight();
    skipping.set(3, leg(4, 3, "DPS", "CGK", wib(5, 23, 0), wib(6, 1, 0)));

    assertThat(PairingLegRules.check("CGK", A320, skipping, LIMITS))
        .containsExactly(new Issue(IssueCode.DUTY_NUMBERS_INVALID, 4));
  }

  @Test
  void legDepartingBeforeThePreviousArrivalIsNotChronological() {
    List<LegDraft> legs = validOvernight();
    legs.set(1, leg(2, 1, "SUB", "CGK", wib(5, 8, 0), wib(5, 9, 30)));

    // Only the ordering problem is reported, not an additional turnaround issue.
    assertThat(PairingLegRules.check("CGK", A320, legs, LIMITS))
        .containsExactly(new Issue(IssueCode.LEGS_NOT_CHRONOLOGICAL, 2));
  }

  @Test
  void emptyLegListIsAnIssue() {
    assertThat(PairingLegRules.check("CGK", A320, List.of(), LIMITS))
        .containsExactly(new Issue(IssueCode.LEGS_MISSING, 0));
  }

  @Test
  void issuesAreOrderedByLegThenCode() {
    List<LegDraft> legs =
        List.of(
            new LegDraft(1, 1, "SUB", "DPS", B737, wib(5, 7, 0), wib(5, 8, 0)),
            new LegDraft(2, 1, "JOG", "SUB", B737, wib(5, 8, 10), wib(5, 9, 0)));

    assertThat(PairingLegRules.check("CGK", A320, legs, LIMITS))
        .containsExactly(
            new Issue(IssueCode.NOT_STARTING_AT_BASE, 1),
            new Issue(IssueCode.AIRCRAFT_TYPE_MISMATCH, 1),
            new Issue(IssueCode.AIRPORT_CHAIN_BROKEN, 2),
            new Issue(IssueCode.NOT_ENDING_AT_BASE, 2),
            new Issue(IssueCode.AIRCRAFT_TYPE_MISMATCH, 2),
            new Issue(IssueCode.TURNAROUND_TOO_SHORT, 2));
  }
}
