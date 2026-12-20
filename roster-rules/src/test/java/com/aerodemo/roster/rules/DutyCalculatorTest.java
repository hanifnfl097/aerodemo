package com.aerodemo.roster.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** PRD 9 "Perhitungan Duty": report, release and flight time per duty of one pairing. */
class DutyCalculatorTest {

  private static final ZoneId WIB = ZoneId.of("Asia/Jakarta");
  private static final DutyOffsets OFFSETS =
      new DutyOffsets(Duration.ofMinutes(60), Duration.ofMinutes(75), Duration.ofMinutes(30));
  private static final UUID ASSIGNMENT = UUID.randomUUID();

  /** WIB wall-clock time on a January 2027 day, as the PRD writes its scenarios. */
  private static Instant wib(int day, int hour, int minute) {
    return LocalDateTime.of(2027, 1, day, hour, minute).atZone(WIB).toInstant();
  }

  private static Leg leg(int dutyNo, int legNo, String from, String to, Instant dep, Instant arr) {
    return new Leg(UUID.randomUUID(), "AD" + (100 + legNo), from, to, dutyNo, legNo, dep, arr);
  }

  /** A two-day pairing: CGK-SUB-CGK on day one is duty 1, CGK-DPS-CGK on day two is duty 2. */
  private static Pairing twoDayPairing() {
    return new Pairing(
        UUID.randomUUID(),
        "P2701-900",
        UUID.randomUUID(),
        "A320",
        UUID.randomUUID(),
        List.of(
            // Given out of order on purpose: the pairing sorts its legs by legNo.
            leg(2, 4, "DPS", "CGK", wib(6, 10, 45), wib(6, 12, 45)),
            leg(1, 1, "CGK", "SUB", wib(5, 7, 0), wib(5, 8, 30)),
            leg(2, 3, "CGK", "DPS", wib(6, 8, 0), wib(6, 10, 0)),
            leg(1, 2, "SUB", "CGK", wib(5, 9, 15), wib(5, 10, 45))));
  }

  @Test
  void cockpitReportsSixtyMinutesBeforeTheFirstLegOfEachDuty() {
    List<Duty> duties = DutyCalculator.duties(twoDayPairing(), RoleGroup.COCKPIT, OFFSETS, null);

    assertThat(duties).extracting(Duty::dutyNo).containsExactly(1, 2);
    assertThat(duties.get(0).report()).isEqualTo(wib(5, 6, 0));
    assertThat(duties.get(1).report()).isEqualTo(wib(6, 7, 0));
  }

  @Test
  void cabinReportsSeventyFiveMinutesBeforeTheFirstLeg() {
    List<Duty> duties = DutyCalculator.duties(twoDayPairing(), RoleGroup.CABIN, OFFSETS, null);

    assertThat(duties.get(0).report()).isEqualTo(wib(5, 5, 45));
    assertThat(duties.get(1).report()).isEqualTo(wib(6, 6, 45));
  }

  @Test
  void releaseIsThirtyMinutesAfterTheLastLegForEveryGroup() {
    for (RoleGroup group : RoleGroup.values()) {
      List<Duty> duties = DutyCalculator.duties(twoDayPairing(), group, OFFSETS, null);

      assertThat(duties.get(0).release()).isEqualTo(wib(5, 11, 15));
      assertThat(duties.get(1).release()).isEqualTo(wib(6, 13, 15));
    }
  }

  @Test
  void flightTimeSumsBlockTimeOfTheLegsInTheDuty() {
    List<Duty> duties = DutyCalculator.duties(twoDayPairing(), RoleGroup.COCKPIT, OFFSETS, null);

    assertThat(duties.get(0).flightTime()).isEqualTo(Duration.ofMinutes(90 + 90));
    assertThat(duties.get(1).flightTime()).isEqualTo(Duration.ofMinutes(120 + 120));
  }

  @Test
  void fdpRunsFromReportToRelease() {
    Duty first = DutyCalculator.duties(twoDayPairing(), RoleGroup.COCKPIT, OFFSETS, null).get(0);
    Duty cabin = DutyCalculator.duties(twoDayPairing(), RoleGroup.CABIN, OFFSETS, null).get(0);

    assertThat(first.fdp()).isEqualTo(Duration.ofHours(5).plusMinutes(15));
    assertThat(cabin.fdp()).isEqualTo(Duration.ofHours(5).plusMinutes(30));
  }

  @Test
  void dutiesCarryTheirLegsAndTheIdsOfPairingAndAssignment() {
    Pairing pairing = twoDayPairing();
    List<Duty> duties = DutyCalculator.duties(pairing, RoleGroup.CABIN, OFFSETS, ASSIGNMENT);

    assertThat(duties)
        .allSatisfy(
            d -> {
              assertThat(d.pairingId()).isEqualTo(pairing.id());
              assertThat(d.assignmentId()).isEqualTo(ASSIGNMENT);
            });
    assertThat(duties.get(0).legs()).extracting(Leg::legNo).containsExactly(1, 2);
    assertThat(duties.get(1).legs()).extracting(Leg::legNo).containsExactly(3, 4);
  }

  @Test
  void singleDutyPairingHasOneDuty() {
    Pairing dayTrip =
        new Pairing(
            UUID.randomUUID(),
            "P2701-901",
            UUID.randomUUID(),
            "A320",
            UUID.randomUUID(),
            List.of(
                leg(1, 1, "CGK", "KNO", wib(4, 7, 0), wib(4, 9, 45)),
                leg(1, 2, "KNO", "CGK", wib(4, 10, 30), wib(4, 13, 15))));

    List<Duty> duties = DutyCalculator.duties(dayTrip, RoleGroup.COCKPIT, OFFSETS, null);

    assertThat(duties).hasSize(1);
    assertThat(duties.get(0).flightTime()).isEqualTo(Duration.ofMinutes(330));
  }

  @Test
  void pairingSpanRunsFromFirstDepartureToLastArrival() {
    Pairing pairing = twoDayPairing();

    assertThat(pairing.legs()).extracting(Leg::legNo).containsExactly(1, 2, 3, 4);
    assertThat(pairing.spanStart()).isEqualTo(wib(5, 7, 0));
    assertThat(pairing.spanEnd()).isEqualTo(wib(6, 12, 45));
  }

  @Test
  void pairingWithoutLegsIsRejected() {
    assertThatThrownBy(
            () ->
                new Pairing(
                    UUID.randomUUID(),
                    "X",
                    UUID.randomUUID(),
                    "A320",
                    UUID.randomUUID(),
                    List.of()))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void reportOffsetDependsOnRoleGroup() {
    assertThat(OFFSETS.reportOffset(RoleGroup.COCKPIT)).isEqualTo(Duration.ofMinutes(60));
    assertThat(OFFSETS.reportOffset(RoleGroup.CABIN)).isEqualTo(Duration.ofMinutes(75));
  }

  @Test
  void severityValuesMatchPrdContract() {
    assertThat(Severity.values()).extracting(Enum::name).containsExactly("ERROR", "WARNING");
  }
}
