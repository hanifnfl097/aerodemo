package com.aerodemo.roster.persistence.rules;

import static org.assertj.core.api.Assertions.assertThat;

import com.aerodemo.roster.persistence.demo.DemoDataConstants;
import com.aerodemo.roster.persistence.demo.DemoDataSeeder;
import com.aerodemo.roster.rules.Crew;
import com.aerodemo.roster.rules.Position;
import com.aerodemo.roster.rules.RosterSnapshot;
import com.aerodemo.roster.testsupport.DatabaseCleaner;
import com.aerodemo.roster.testsupport.persistence.PersistenceIntegrationTest;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** PRD 9 "Pemuat input": what the snapshot of a period holds, on the demo seed. */
@PersistenceIntegrationTest
class RuleInputLoaderIT {

  @Autowired DemoDataSeeder seeder;
  @Autowired RuleInputLoader loader;
  @Autowired RuleSettings rules;
  @Autowired JdbcTemplate jdbc;
  @Autowired DatabaseCleaner cleaner;

  private UUID periodId;

  @BeforeEach
  void seed() {
    cleaner.truncateAll();
    seeder.seed();
    periodId = jdbc.queryForObject("select id from roster_periods", UUID.class);
  }

  /** PRD 13.6: one crew member over any window, filtered by period status. */
  @Test
  void loadForCrewTakesTheWindowAndThePeriodStatuses() {
    UUID captain = crewId(DemoDataConstants.T1_CREW);
    java.time.Instant from = LocalDateTime.of(2027, 1, 1, 0, 0).atZone(rules.zone()).toInstant();
    java.time.Instant to = LocalDateTime.of(2027, 2, 1, 0, 0).atZone(rules.zone()).toInstant();

    RosterSnapshot draft =
        loader.loadForCrew(
            Set.of(captain),
            from,
            to,
            Set.of(com.aerodemo.roster.persistence.roster.PeriodStatus.DRAFT));
    assertThat(draft.crew()).containsOnlyKeys(captain);
    assertThat(draft.assignments()).hasSize(5).allMatch(a -> a.crewId().equals(captain));
    assertThat(draft.pairings()).hasSize(5);

    RosterSnapshot published =
        loader.loadForCrew(
            Set.of(captain),
            from,
            to,
            Set.of(com.aerodemo.roster.persistence.roster.PeriodStatus.PUBLISHED));
    assertThat(published.assignments()).isEmpty();
    assertThat(published.crew()).containsOnlyKeys(captain);

    RosterSnapshot outside =
        loader.loadForCrew(
            Set.of(captain),
            to,
            to.plus(Duration.ofDays(30)),
            Set.of(com.aerodemo.roster.persistence.roster.PeriodStatus.DRAFT));
    assertThat(outside.assignments()).isEmpty();

    assertThat(
            loader
                .loadForCrew(
                    Set.of(),
                    from,
                    to,
                    Set.of(com.aerodemo.roster.persistence.roster.PeriodStatus.DRAFT))
                .crew())
        .isEmpty();
  }

  @Test
  void windowRunsFromSevenDaysBeforeTheYearToTheEndOfThePeriod() {
    RuleInputLoader.Window window = loader.window(periodId, rules.zone());

    assertThat(window.from())
        .isEqualTo(LocalDateTime.of(2026, 12, 25, 0, 0).atZone(rules.zone()).toInstant());
    assertThat(window.to())
        .isEqualTo(LocalDateTime.of(2027, 2, 1, 0, 0).atZone(rules.zone()).toInstant());
  }

  @Test
  void emptyScopeLoadsEveryActiveCrewMemberAndEveryPairingOfThePeriod() {
    RosterSnapshot snapshot = loader.load(periodId, Set.of(), Set.of(), rules.zone());

    assertThat(snapshot.crew()).hasSize(DemoDataConstants.CREW_MEMBERS);
    assertThat(snapshot.pairings()).hasSize(DemoDataConstants.PAIRINGS);
    assertThat(snapshot.assignments()).hasSize(DemoDataConstants.ASSIGNMENTS);
    assertThat(snapshot.complementByAircraftType().values())
        .singleElement()
        .satisfies(
            c ->
                assertThat(c)
                    .containsEntry(Position.CAPTAIN, 1)
                    .containsEntry(Position.FLIGHT_ATTENDANT, 3));
    assertThat(snapshot.airportCodes()).hasSize(DemoDataConstants.AIRPORTS).containsValue("CGK");
  }

  @Test
  void scopeLoadsOnlyThatCrewTheirPairingsAndTheExtraPairings() {
    UUID captain = crewId(DemoDataConstants.T1_CREW);
    UUID extra = pairingId("P2701-T1-6");

    RosterSnapshot snapshot = loader.load(periodId, Set.of(captain), Set.of(extra), rules.zone());

    assertThat(snapshot.crew()).containsOnlyKeys(captain);
    assertThat(snapshot.assignments()).hasSize(5).allMatch(a -> a.crewId().equals(captain));
    assertThat(snapshot.pairings().values())
        .extracting(p -> p.code())
        .containsExactlyInAnyOrder(
            "P2701-T1-1", "P2701-T1-2", "P2701-T1-3", "P2701-T1-4", "P2701-T1-5", "P2701-T1-6");
    Crew crew = snapshot.crew().get(captain);
    assertThat(crew.employeeNo()).isEqualTo(DemoDataConstants.T1_CREW);
    assertThat(crew.qualifications()).hasSize(1);
    assertThat(crew.credentials()).hasSize(3);
    assertThat(snapshot.pairings().get(extra).legs())
        .extracting(l -> l.origin() + "-" + l.destination())
        .containsExactly("CGK-DPS", "DPS-CGK");
  }

  @Test
  void inactiveCrewIsLoadedWhenInScopeButNotForTheWholePeriod() {
    UUID member = crewId("AD-1030");
    jdbc.update("delete from assignments where crew_member_id = ?", member);
    jdbc.update("update crew_members set status = 'INACTIVE' where id = ?", member);

    assertThat(loader.load(periodId, Set.of(member), Set.of(), rules.zone()).crew().get(member))
        .satisfies(c -> assertThat(c.active()).isFalse());
    assertThat(loader.load(periodId, Set.of(), Set.of(), rules.zone()).crew())
        .doesNotContainKey(member);
  }

  @Test
  void inactiveCrewWithAssignmentsIsStillLoadedForThePeriod() {
    UUID member =
        jdbc.queryForObject(
            "select crew_member_id from assignments order by span_start limit 1", UUID.class);
    jdbc.update("update crew_members set status = 'INACTIVE' where id = ?", member);

    assertThat(loader.load(periodId, Set.of(), Set.of(), rules.zone()).crew()).containsKey(member);
  }

  @Test
  void hourBaselineAndAbsencesAreLoaded() {
    UUID member = crewId(DemoDataConstants.T4_CREW);
    jdbc.update(
        "insert into crew_hour_baselines (id, crew_member_id, calendar_year, flight_minutes)"
            + " values (gen_random_uuid(), ?, 2027, 600)",
        member);

    Crew crew = loader.load(periodId, Set.of(member), Set.of(), rules.zone()).crew().get(member);

    assertThat(crew.baselineFlightTimeByYear()).containsEntry(2027, Duration.ofHours(10));
    assertThat(crew.absences())
        .singleElement()
        .satisfies(a -> assertThat(a.startDate()).isEqualTo(DemoDataConstants.T4_LEAVE_START));
  }

  @Test
  void cancelledPairingsAndTheirAssignmentsAreLeftOut() {
    UUID pairing = pairingId("P2701-T1-1");
    jdbc.update("update pairings set status = 'CANCELLED' where id = ?", pairing);

    RosterSnapshot snapshot =
        loader.load(periodId, Set.of(crewId(DemoDataConstants.T1_CREW)), Set.of(), rules.zone());

    assertThat(snapshot.pairings()).doesNotContainKey(pairing);
    assertThat(snapshot.assignments()).hasSize(4);
  }

  private UUID crewId(String employeeNo) {
    return jdbc.queryForObject(
        "select id from crew_members where employee_no = ?", UUID.class, employeeNo);
  }

  private UUID pairingId(String code) {
    return jdbc.queryForObject("select id from pairings where code = ?", UUID.class, code);
  }
}
