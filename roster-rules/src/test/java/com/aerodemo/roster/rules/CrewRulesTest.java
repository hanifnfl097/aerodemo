package com.aerodemo.roster.rules;

import static com.aerodemo.roster.rules.testing.PairingBuilder.pairing;
import static com.aerodemo.roster.rules.testing.SnapshotBuilder.snapshot;
import static com.aerodemo.roster.rules.testing.Wib.jan;
import static org.assertj.core.api.Assertions.assertThat;

import com.aerodemo.roster.rules.testing.CrewBuilder;
import com.aerodemo.roster.rules.testing.Engine;
import com.aerodemo.roster.rules.testing.Ids;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** R09 to R14 with the boundary cases of PRD 20. */
class CrewRulesTest {

  private static List<Violation> of(String code, List<Violation> violations) {
    return violations.stream().filter(v -> v.code().equals(code)).toList();
  }

  private static Pairing on(String code, Instant departure) {
    return pairing(code).leg("CGK", "SUB", departure, departure.plusSeconds(5400)).build();
  }

  @Nested
  class R09 {

    private List<Violation> ratedFrom(LocalDate from, LocalDate until, Instant departure) {
      Crew crew = CrewBuilder.firstOfficer("AD-1010").rated(Ids.A320, from, until).build();
      return Engine.validate(snapshot().assign(crew, on("P-Q", departure)).build());
    }

    @Test
    void emptyValidUntilMeansNoEnd() {
      assertThat(
              of("QUALIFICATION_MISSING", ratedFrom(LocalDate.of(2020, 1, 1), null, jan(30, 8, 0))))
          .isEmpty();
    }

    @Test
    void boundaryDatesAreInclusive() {
      LocalDate tenth = LocalDate.of(2027, 1, 10);
      assertThat(of("QUALIFICATION_MISSING", ratedFrom(tenth, tenth, jan(10, 8, 0)))).isEmpty();
      assertThat(of("QUALIFICATION_MISSING", ratedFrom(tenth, tenth, jan(11, 8, 0)))).hasSize(1);
    }

    @Test
    void legOnTheDayBeforeValidFromViolates() {
      assertThat(
              of(
                  "QUALIFICATION_MISSING",
                  ratedFrom(LocalDate.of(2027, 1, 10), null, jan(9, 23, 0))))
          .singleElement()
          .satisfies(
              v ->
                  assertThat(v.message())
                      .isEqualTo(
                          "Kru AD-1010 (AD-1010) tidak punya type rating A320 yang berlaku pada"
                              + " 9 Jan 2027 untuk pairing P-Q (R09)."));
    }

    @Test
    void aRatingOnAnotherTypeDoesNotCount() {
      Crew crew =
          CrewBuilder.firstOfficer("AD-1011")
              .rated(Ids.B738, LocalDate.of(2020, 1, 1), null)
              .build();
      assertThat(
              of(
                  "QUALIFICATION_MISSING",
                  Engine.validate(snapshot().assign(crew, on("P-Q", jan(5, 8, 0))).build())))
          .hasSize(1);
    }
  }

  @Nested
  class R10 {

    private List<Violation> medicalUntil(LocalDate until, Instant arrivalDay) {
      Crew crew =
          CrewBuilder.firstOfficer("AD-1007")
              .credential(CredentialType.MEDICAL, LocalDate.of(2026, 1, 20), until)
              .build();
      Pairing pairing =
          pairing("P-T3").leg("CGK", "SUB", arrivalDay.minusSeconds(5400), arrivalDay).build();
      return Engine.validate(snapshot().assign(crew, pairing).build());
    }

    @Test
    void validExactlyUntilTheLastLegDatePasses() {
      var violations = medicalUntil(LocalDate.of(2027, 1, 20), jan(20, 22, 0));
      assertThat(of("CREDENTIAL_EXPIRED", violations)).isEmpty();
      assertThat(of("CREDENTIAL_EXPIRING_SOON", violations))
          .singleElement()
          .satisfies(v -> assertThat(v.params()).containsEntry("days", "0"));
    }

    @Test
    void endingTheDayBeforeTheLastLegViolates() {
      assertThat(of("CREDENTIAL_EXPIRED", medicalUntil(LocalDate.of(2027, 1, 20), jan(21, 8, 0))))
          .singleElement()
          .satisfies(
              v ->
                  assertThat(v.message())
                      .isEqualTo(
                          "Medical milik Kru AD-1007 (AD-1007) tidak berlaku sepanjang pairing"
                              + " P-T3: berlaku sampai 20 Jan 2027, pairing selesai 21 Jan 2027"
                              + " (R10)."));
    }

    @Test
    void warningAtThirtyDaysButNotThirtyOne() {
      assertThat(
              of(
                  "CREDENTIAL_EXPIRING_SOON",
                  medicalUntil(LocalDate.of(2027, 2, 19), jan(20, 8, 0))))
          .singleElement()
          .satisfies(
              v -> {
                assertThat(v.severity()).isEqualTo(Severity.WARNING);
                assertThat(v.actual()).isEqualByComparingTo("30");
                assertThat(v.unit()).isEqualTo("DAYS");
              });
      assertThat(
              of(
                  "CREDENTIAL_EXPIRING_SOON",
                  medicalUntil(LocalDate.of(2027, 2, 20), jan(20, 8, 0))))
          .isEmpty();
    }

    @Test
    void aMissingRequiredCredentialIsExpiredAndCabinNeedsNoLicense() {
      Crew cockpit = CrewBuilder.captain("AD-1001").withoutCredentials().build();
      Crew cabin =
          CrewBuilder.attendant("AD-1020")
              .withoutCredentials()
              .credential(
                  CredentialType.MEDICAL, LocalDate.of(2026, 1, 1), LocalDate.of(2028, 1, 1))
              .credential(
                  CredentialType.SEP_TRAINING, LocalDate.of(2026, 1, 1), LocalDate.of(2028, 1, 1))
              .build();
      Pairing pairing = on("P-X", jan(5, 8, 0));
      var violations =
          Engine.validate(snapshot().assign(cockpit, pairing).assign(cabin, pairing).build());
      assertThat(of("CREDENTIAL_EXPIRED", violations))
          .hasSize(3)
          .allSatisfy(v -> assertThat(v.employeeNo()).isEqualTo("AD-1001"))
          .anySatisfy(v -> assertThat(v.message()).contains("berlaku sampai tidak ada"));
    }
  }

  @Nested
  class R11 {

    private List<Violation> withLeaveUntilThe14th(Instant departure) {
      Crew crew =
          CrewBuilder.firstOfficer("AD-1009")
              .absence(
                  AbsenceType.ANNUAL_LEAVE, LocalDate.of(2027, 1, 12), LocalDate.of(2027, 1, 14))
              .build();
      return Engine.validate(snapshot().assign(crew, on("P-T4", departure)).build());
    }

    @Test
    void departureAfterMidnightFollowingTheLastDayPasses() {
      assertThat(of("ABSENCE_CONFLICT", withLeaveUntilThe14th(jan(15, 0, 30)))).isEmpty();
    }

    @Test
    void departureOnTheLastEveningViolates() {
      assertThat(of("ABSENCE_CONFLICT", withLeaveUntilThe14th(jan(14, 23, 30))))
          .singleElement()
          .satisfies(
              v ->
                  assertThat(v.message())
                      .isEqualTo(
                          "Kru AD-1009 (AD-1009) berstatus cuti tahunan pada 12 Jan 2027 sampai"
                              + " 14 Jan 2027, bentrok dengan pairing P-T4 (R11)."));
    }
  }

  @Nested
  class R12 {

    private final Crew captain = CrewBuilder.captain("AD-1001").build();

    @Test
    void touchingSpansDoNotOverlap() {
      Pairing a = pairing("P-A").leg("CGK", "SUB", jan(15, 8, 0), jan(15, 10, 0)).build();
      Pairing b = pairing("P-B").leg("CGK", "SUB", jan(15, 10, 0), jan(15, 12, 0)).build();
      assertThat(Engine.codes(snapshot().assign(captain, a, b).build()))
          .doesNotContain("ASSIGNMENT_OVERLAP");
    }

    @Test
    void anOverlapNamesBothPairings() {
      Pairing a = pairing("P2701-T6-A").leg("CGK", "JOG", jan(15, 8, 0), jan(15, 12, 0)).build();
      Pairing b = pairing("P2701-T6-B").leg("CGK", "JOG", jan(15, 10, 0), jan(15, 14, 0)).build();
      assertThat(
              of("ASSIGNMENT_OVERLAP", Engine.validate(snapshot().assign(captain, a, b).build())))
          .singleElement()
          .satisfies(
              v -> {
                assertThat(v.pairingIds()).containsExactly(a.id(), b.id());
                assertThat(v.windowStart()).isEqualTo(jan(15, 10, 0));
                assertThat(v.windowEnd()).isEqualTo(jan(15, 12, 0));
                assertThat(v.message())
                    .isEqualTo(
                        "Kru AD-1001 (AD-1001) ditugaskan ke pairing P2701-T6-B dan P2701-T6-A"
                            + " pada waktu yang tumpang tindih (R12).");
              });
    }
  }

  @Nested
  class R13 {

    @Test
    void inactiveCrewIsAnError() {
      Crew crew = CrewBuilder.captain("AD-1002").inactive().build();
      assertThat(
              of(
                  "CREW_INACTIVE",
                  Engine.validate(
                      snapshot()
                          .assign(crew, on("P-1", jan(5, 8, 0)), on("P-2", jan(7, 8, 0)))
                          .build())))
          .singleElement()
          .satisfies(v -> assertThat(v.pairingIds()).hasSize(2));
    }

    @Test
    void wrongPositionIsAnError() {
      Crew crew = CrewBuilder.firstOfficer("AD-1008").build();
      assertThat(
              of(
                  "POSITION_MISMATCH",
                  Engine.validate(
                      snapshot()
                          .assign(crew, on("P-1", jan(5, 8, 0)), Position.CAPTAIN, 1)
                          .build())))
          .singleElement()
          .satisfies(
              v ->
                  assertThat(v.message())
                      .isEqualTo(
                          "Kru AD-1008 (AD-1008) berposisi first officer dan tidak dapat mengisi"
                              + " slot kapten (R13)."));
    }

    @Test
    void anotherBaseIsOnlyAWarning() {
      Crew crew = CrewBuilder.captain("AD-1005").basedAt(Ids.SUB).build();
      var violations =
          Engine.validate(snapshot().assign(crew, on("P-1", jan(5, 8, 0))).build(), crew);
      assertThat(violations)
          .singleElement()
          .satisfies(
              v -> {
                assertThat(v.code()).isEqualTo("BASE_MISMATCH");
                assertThat(v.severity()).isEqualTo(Severity.WARNING);
                assertThat(v.message())
                    .isEqualTo(
                        "Base Kru AD-1005 (AD-1005) adalah SUB, sedangkan pairing P-1 berbasis di"
                            + " CGK (R13).");
              });
    }
  }

  @Nested
  class R14 {

    private final Pairing pairing = on("P-K", jan(5, 8, 0));
    private final Crew captain = CrewBuilder.captain("AD-1001").build();

    private com.aerodemo.roster.rules.testing.SnapshotBuilder fiveOfSix() {
      return snapshot()
          .assign(captain, pairing)
          .assign(CrewBuilder.firstOfficer("AD-1007").build(), pairing)
          .assign(CrewBuilder.purser("AD-1013").build(), pairing)
          .assign(CrewBuilder.attendant("AD-1017").build(), pairing, Position.FLIGHT_ATTENDANT, 1)
          .assign(CrewBuilder.attendant("AD-1018").build(), pairing, Position.FLIGHT_ATTENDANT, 2);
    }

    @Test
    void oneMissingSeatGivesOneWarning() {
      assertThat(Engine.validate(fiveOfSix().build()))
          .singleElement()
          .satisfies(
              v -> {
                assertThat(v.code()).isEqualTo("COMPLEMENT_INCOMPLETE");
                assertThat(v.crewId()).isNull();
                assertThat(v.message())
                    .isEqualTo(
                        "Pairing P-K baru terisi 2 dari 3 untuk posisi pramugari/pramugara (R14).");
              });
    }

    @Test
    void complementIsOnlyCheckedForAnEmptyCrewScope() {
      assertThat(Engine.validate(fiveOfSix().build(), captain)).isEmpty();
    }

    @Test
    void slotNumberAboveTheRequiredCountIsAnError() {
      var violations =
          Engine.validate(
              snapshot().assign(captain, pairing, Position.CAPTAIN, 2).build(), captain);
      assertThat(violations)
          .singleElement()
          .satisfies(
              v -> {
                assertThat(v.code()).isEqualTo("SLOT_OUT_OF_RANGE");
                assertThat(v.message())
                    .isEqualTo("Slot 2 untuk kapten pada pairing P-K melebihi kebutuhan 1 (R14).");
              });
    }
  }
}
