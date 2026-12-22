package com.aerodemo.roster.rules;

import static com.aerodemo.roster.rules.testing.PairingBuilder.roundTrip;
import static com.aerodemo.roster.rules.testing.SnapshotBuilder.snapshot;
import static org.assertj.core.api.Assertions.assertThat;

import com.aerodemo.roster.rules.testing.CrewBuilder;
import com.aerodemo.roster.rules.testing.Ids;
import com.aerodemo.roster.rules.testing.TestRules;
import com.aerodemo.roster.rules.testing.Wib;
import java.time.Duration;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** PRD 17.2: the solver's static candidate filter reuses R09 to R13 and requires the same base. */
class StaticEligibilityTest {

  private static final Pairing JAN_10 = roundTrip("P-10", Wib.jan(10, 8, 0), Duration.ofHours(2));
  private static final RulesConfig CONFIG = TestRules.defaults();

  private static StaticEligibility.Result check(
      RosterSnapshot snapshot, Crew crew, Pairing pairing, Position position) {
    return StaticEligibility.check(snapshot, crew.id(), pairing.id(), position, CONFIG, Wib.ZONE);
  }

  private static StaticEligibility.Result check(Crew crew) {
    return check(snapshot().crew(crew).pairing(JAN_10).build(), crew, JAN_10, crew.position());
  }

  @Test
  void eligibleCrewPasses() {
    StaticEligibility.Result result = check(CrewBuilder.captain("AD-1").build());

    assertThat(result.eligible()).isTrue();
    assertThat(result.reasons()).isEmpty();
  }

  @Test
  void r09MissingQualificationExcludes() {
    Crew crew = CrewBuilder.captain("AD-1").rated(Ids.B738, LocalDate.of(2020, 1, 1), null).build();

    assertThat(check(crew).reasons()).containsExactly("QUALIFICATION_MISSING");
  }

  @Test
  void r10ExpiredCredentialExcludesButExpiringSoonDoesNot() {
    Crew expired =
        CrewBuilder.captain("AD-1")
            .credential(CredentialType.MEDICAL, LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 9))
            .build();
    Crew expiring =
        CrewBuilder.captain("AD-2")
            .credential(CredentialType.MEDICAL, LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 20))
            .build();

    assertThat(check(expired).reasons()).containsExactly("CREDENTIAL_EXPIRED");
    assertThat(check(expiring).eligible()).isTrue();
  }

  @Test
  void r11AbsenceExcludes() {
    Crew crew =
        CrewBuilder.captain("AD-1")
            .absence(AbsenceType.ANNUAL_LEAVE, LocalDate.of(2027, 1, 9), LocalDate.of(2027, 1, 11))
            .build();

    assertThat(check(crew).reasons()).containsExactly("ABSENCE_CONFLICT");
  }

  @Test
  void r12OverlapWithAnExistingAssignmentExcludes() {
    Crew crew = CrewBuilder.captain("AD-1").build();
    Pairing overlapping = roundTrip("P-10B", Wib.jan(10, 9, 0), Duration.ofHours(2));
    RosterSnapshot snapshot = snapshot().assign(crew, overlapping).pairing(JAN_10).build();

    assertThat(check(snapshot, crew, JAN_10, Position.CAPTAIN).reasons())
        .containsExactly("ASSIGNMENT_OVERLAP");
  }

  @Test
  void overlapsAmongExistingAssignmentsAloneDoNotExclude() {
    Crew crew = CrewBuilder.captain("AD-1").build();
    Pairing first = roundTrip("P-1", Wib.jan(3, 8, 0), Duration.ofHours(2));
    Pairing second = roundTrip("P-2", Wib.jan(3, 9, 0), Duration.ofHours(2));
    RosterSnapshot snapshot = snapshot().assign(crew, first, second).pairing(JAN_10).build();

    assertThat(check(snapshot, crew, JAN_10, Position.CAPTAIN).eligible()).isTrue();
  }

  @Test
  void r13InactiveCrewAndOtherPositionExclude() {
    Crew inactive = CrewBuilder.captain("AD-1").inactive().build();
    Crew officer = CrewBuilder.firstOfficer("AD-2").build();
    RosterSnapshot snapshot = snapshot().crew(officer).pairing(JAN_10).build();

    assertThat(check(inactive).reasons()).containsExactly("CREW_INACTIVE");
    assertThat(check(snapshot, officer, JAN_10, Position.CAPTAIN).reasons())
        .containsExactly("POSITION_MISMATCH");
  }

  /** R13 only warns about another base; the solver does not propose such crew (PRD 17.2). */
  @Test
  void otherBaseExcludesAlthoughTheRuleOnlyWarns() {
    Crew crew = CrewBuilder.captain("AD-1").basedAt(Ids.SUB).build();

    assertThat(check(crew).reasons()).containsExactly("BASE_MISMATCH");
  }

  @Test
  void everyReasonIsReportedOnceInCodeOrder() {
    Crew crew =
        CrewBuilder.captain("AD-1")
            .inactive()
            .basedAt(Ids.SUB)
            .rated(Ids.B738, LocalDate.of(2020, 1, 1), null)
            .build();

    assertThat(check(crew).reasons())
        .containsExactly("BASE_MISMATCH", "CREW_INACTIVE", "QUALIFICATION_MISSING");
  }
}
