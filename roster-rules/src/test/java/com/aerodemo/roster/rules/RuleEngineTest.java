package com.aerodemo.roster.rules;

import static com.aerodemo.roster.rules.testing.PairingBuilder.pairing;
import static com.aerodemo.roster.rules.testing.SnapshotBuilder.snapshot;
import static com.aerodemo.roster.rules.testing.Wib.jan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aerodemo.roster.rules.testing.CrewBuilder;
import com.aerodemo.roster.rules.testing.Engine;
import com.aerodemo.roster.rules.testing.Ids;
import com.aerodemo.roster.rules.testing.SnapshotBuilder;
import com.aerodemo.roster.rules.testing.TestRules;
import com.aerodemo.roster.rules.testing.Wib;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** PRD 9 engine guarantees: scope, order, messages and snapshot copies. */
class RuleEngineTest {

  private final Crew captain = CrewBuilder.captain("AD-1001").build();
  private final Crew officer = CrewBuilder.firstOfficer("AD-1007").inactive().build();
  private final Pairing early =
      pairing("P-1").leg("CGK", "SUB", jan(5, 8, 0), jan(5, 9, 30)).build();
  private final Pairing late =
      pairing("P-2").leg("CGK", "SUB", jan(9, 8, 0), jan(9, 9, 30)).build();

  @Test
  void scopeLimitsTheEvaluatedCrew() {
    var snapshot =
        snapshot().assign(captain, early).assign(officer, early, Position.CAPTAIN, 2).build();
    assertThat(Engine.validate(snapshot, captain)).isEmpty();
    assertThat(Engine.validate(snapshot, officer))
        .extracting(Violation::code)
        .containsExactly("CREW_INACTIVE", "POSITION_MISMATCH", "SLOT_OUT_OF_RANGE");
  }

  @Test
  void outputIsOrderedBySeverityEmployeeWindowAndCode() {
    Crew based = CrewBuilder.captain("AD-1000").basedAt(Ids.SUB).build();
    var violations =
        Engine.validate(
            snapshot()
                .assign(based, late, early)
                .assign(officer, late, Position.CAPTAIN, 1)
                .build());
    assertThat(violations)
        .extracting(v -> v.severity() + " " + v.employeeNo() + " " + v.code())
        .containsExactly(
            "ERROR AD-1007 CREW_INACTIVE",
            "ERROR AD-1007 POSITION_MISMATCH",
            "WARNING AD-1000 BASE_MISMATCH",
            "WARNING AD-1000 BASE_MISMATCH",
            "WARNING null COMPLEMENT_INCOMPLETE",
            "WARNING null COMPLEMENT_INCOMPLETE",
            "WARNING null COMPLEMENT_INCOMPLETE",
            "WARNING null COMPLEMENT_INCOMPLETE",
            "WARNING null COMPLEMENT_INCOMPLETE",
            "WARNING null COMPLEMENT_INCOMPLETE");
    assertThat(violations.get(2).windowStart()).isEqualTo(early.spanStart());
    assertThat(violations.get(3).windowStart()).isEqualTo(late.spanStart());
  }

  @Test
  void everyViolationCarriesItsMessage() {
    var violations = Engine.validate(snapshot().assign(officer, early).build());
    assertThat(violations)
        .allSatisfy(v -> assertThat(v.message()).isNotBlank().doesNotContain("{"));
  }

  @Test
  void proposalsWithoutIdAreReferencedByPairing() {
    RosterSnapshot base = snapshot().crew(captain).pairing(early).build();
    RosterSnapshot proposed =
        base.with(
            List.of(new Assignment(null, early.id(), captain.id(), Position.FIRST_OFFICER, 1)),
            List.of());
    assertThat(Engine.validate(proposed, captain))
        .singleElement()
        .satisfies(
            v -> {
              assertThat(v.code()).isEqualTo("POSITION_MISMATCH");
              assertThat(v.assignmentIds()).isEmpty();
              assertThat(v.pairingIds()).containsExactly(early.id());
            });
    assertThat(base.assignments()).isEmpty();
  }

  @Test
  void withRemovesByIdAndKeepsTheOriginalUntouched() {
    RosterSnapshot original = snapshot().assign(captain, early, late).build();
    RosterSnapshot without =
        original.with(List.of(), List.of(SnapshotBuilder.assignmentId(captain, early)));
    assertThat(without.assignments()).extracting(Assignment::pairingId).containsExactly(late.id());
    assertThat(original.assignments()).hasSize(2);
  }

  @Test
  void crewMissingFromTheSnapshotIsSkipped() {
    var snapshot = snapshot().assign(captain, early).build();
    var report =
        Engine.STANDARD.validate(
            snapshot, TestRules.defaults(), Wib.ZONE, Set.of(Ids.of("someone-else")));
    assertThat(report.violations()).isEmpty();
    assertThat(report.hasErrors()).isFalse();
    assertThat(report.errorCount()).isZero();
    assertThat(report.warningCount()).isZero();
  }

  @Test
  void configRejectsANonsenseThreshold() {
    RulesConfig d = TestRules.defaults();
    assertThatThrownBy(
            () ->
                new RulesConfig(
                    d.duty(),
                    d.flightTime(),
                    d.fdpMax(),
                    d.rest(),
                    d.weeklyFree(),
                    d.credentials(),
                    0,
                    true))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new RulesConfig.WeeklyFree(d.weeklyFree().minFreePeriod(), 0))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void qualificationCoversOnlyItsTypeAndDates() {
    Qualification q =
        new Qualification(Ids.A320, LocalDate.of(2027, 1, 10), LocalDate.of(2027, 1, 12));
    assertThat(q.covers(Ids.A320, LocalDate.of(2027, 1, 10))).isTrue();
    assertThat(q.covers(Ids.A320, LocalDate.of(2027, 1, 13))).isFalse();
    assertThat(q.covers(Ids.B738, LocalDate.of(2027, 1, 11))).isFalse();
  }
}
