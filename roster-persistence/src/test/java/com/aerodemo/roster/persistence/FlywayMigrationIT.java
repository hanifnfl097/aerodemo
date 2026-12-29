package com.aerodemo.roster.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aerodemo.roster.testsupport.DatabaseCleaner;
import com.aerodemo.roster.testsupport.persistence.PersistenceIntegrationTest;
import jakarta.persistence.EntityManagerFactory;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** PRD 8: migrations V1 to V13 build the schema of PRD 7 and its constraints hold. */
@PersistenceIntegrationTest
class FlywayMigrationIT {

  private static final String CHECK_VIOLATION = "23514";
  private static final String EXCLUSION_VIOLATION = "23P01";
  private static final String UNIQUE_VIOLATION = "23505";

  @Autowired JdbcTemplate jdbc;
  @Autowired DatabaseCleaner cleaner;
  @Autowired EntityManagerFactory entityManagerFactory;
  @Autowired TransactionTemplate transactions;

  @BeforeEach
  void clean() {
    cleaner.truncateAll();
  }

  @Test
  void createsEveryTableOfPrdSectionSeven() {
    List<String> tables =
        jdbc.queryForList(
            "select tablename from pg_tables where schemaname = 'public'", String.class);

    assertThat(tables)
        .contains(
            "airports",
            "aircraft_types",
            "aircraft_type_complements",
            "crew_members",
            "crew_qualifications",
            "crew_credentials",
            "crew_hour_baselines",
            "crew_absences",
            "users",
            "refresh_tokens",
            "roster_periods",
            "flights",
            "pairings",
            "pairing_legs",
            "solver_runs",
            "solver_suggestions",
            "assignments",
            "leave_requests",
            "swap_requests",
            "audit_events",
            "notifications",
            "idempotency_keys");
  }

  @Test
  void overlappingAssignmentsOfOneCrewMemberAreRejected() {
    UUID crew = insertCrew("AD-9001", "COCKPIT", "CAPTAIN");
    UUID period = insertPeriod("2027-01", "2027-01-01", "2027-01-31");
    UUID first = insertPairing(period, "P-1", "2027-01-15T01:00:00Z", "2027-01-15T05:00:00Z");
    UUID second = insertPairing(period, "P-2", "2027-01-15T03:00:00Z", "2027-01-15T07:00:00Z");
    insertAssignment(first, crew, 1, "2027-01-15T01:00:00Z", "2027-01-15T05:00:00Z");

    assertThatThrownBy(
            () -> insertAssignment(second, crew, 1, "2027-01-15T03:00:00Z", "2027-01-15T07:00:00Z"))
        .satisfies(e -> assertThat(sqlState(e)).isEqualTo(EXCLUSION_VIOLATION))
        .hasMessageContaining("ex_assignment_no_overlap");
  }

  @Test
  void touchingAssignmentSpansDoNotOverlap() {
    UUID crew = insertCrew("AD-9001", "COCKPIT", "CAPTAIN");
    UUID period = insertPeriod("2027-01", "2027-01-01", "2027-01-31");
    UUID first = insertPairing(period, "P-1", "2027-01-15T01:00:00Z", "2027-01-15T05:00:00Z");
    UUID second = insertPairing(period, "P-2", "2027-01-15T05:00:00Z", "2027-01-15T07:00:00Z");
    insertAssignment(first, crew, 1, "2027-01-15T01:00:00Z", "2027-01-15T05:00:00Z");

    insertAssignment(second, crew, 1, "2027-01-15T05:00:00Z", "2027-01-15T07:00:00Z");

    assertThat(jdbc.queryForObject("select count(*) from assignments", Integer.class)).isEqualTo(2);
  }

  @Test
  void slotAndCrewAreUniquePerPairing() {
    UUID crew = insertCrew("AD-9001", "COCKPIT", "CAPTAIN");
    UUID other = insertCrew("AD-9002", "COCKPIT", "CAPTAIN");
    UUID period = insertPeriod("2027-01", "2027-01-01", "2027-01-31");
    UUID pairing = insertPairing(period, "P-1", "2027-01-15T01:00:00Z", "2027-01-15T05:00:00Z");
    insertAssignment(pairing, crew, 1, "2027-01-15T01:00:00Z", "2027-01-15T05:00:00Z");

    assertThatThrownBy(
            () ->
                insertAssignment(pairing, other, 1, "2027-01-15T01:00:00Z", "2027-01-15T05:00:00Z"))
        .hasMessageContaining("uq_assignment_slot");
    assertThatThrownBy(
            () ->
                insertAssignment(pairing, crew, 2, "2027-01-15T01:00:00Z", "2027-01-15T05:00:00Z"))
        .hasMessageContaining("uq_assignment_crew_pairing");
  }

  /** PRD 8: the constraint is deferrable so a swap of two overlapping duties fits in one tx. */
  @Test
  void overlapCheckCanBeDeferredInsideOneTransaction() {
    UUID crewA = insertCrew("AD-9001", "COCKPIT", "CAPTAIN");
    UUID crewB = insertCrew("AD-9002", "COCKPIT", "CAPTAIN");
    UUID period = insertPeriod("2027-01", "2027-01-01", "2027-01-31");
    UUID p1 = insertPairing(period, "P-1", "2027-01-15T01:00:00Z", "2027-01-15T05:00:00Z");
    UUID p2 = insertPairing(period, "P-2", "2027-01-15T03:00:00Z", "2027-01-15T07:00:00Z");
    UUID a1 = insertAssignment(p1, crewA, 1, "2027-01-15T01:00:00Z", "2027-01-15T05:00:00Z");
    UUID a2 = insertAssignment(p2, crewB, 1, "2027-01-15T03:00:00Z", "2027-01-15T07:00:00Z");

    transactions.executeWithoutResult(
        status -> {
          jdbc.execute("set constraints ex_assignment_no_overlap deferred");
          // Halfway through, crew B holds both overlapping pairings; fine until commit.
          jdbc.update("update assignments set crew_member_id = ? where id = ?", crewB, a1);
          jdbc.update("update assignments set crew_member_id = ? where id = ?", crewA, a2);
        });

    assertThat(
            jdbc.queryForObject(
                "select crew_member_id from assignments where id = ?", UUID.class, a1))
        .isEqualTo(crewB);
  }

  /** V11: one QUEUED or RUNNING solver run per period; finished runs do not count. */
  @Test
  void onlyOneActiveSolverRunPerPeriod() {
    insertUser("scheduler9", "SCHEDULER", null);
    UUID user =
        jdbc.queryForObject("select id from users where username = 'scheduler9'", UUID.class);
    UUID period = insertPeriod("2027-01", "2027-01-01", "2027-01-31");
    String insert =
        "insert into solver_runs (roster_period_id, requested_by, status) values (?, ?, ?)";
    jdbc.update(insert, period, user, "SUCCEEDED");
    jdbc.update(insert, period, user, "QUEUED");

    assertThatThrownBy(() -> jdbc.update(insert, period, user, "RUNNING"))
        .satisfies(e -> assertThat(sqlState(e)).isEqualTo(UNIQUE_VIOLATION))
        .hasMessageContaining("ux_solver_runs_active_period");
  }

  /** V13: deleting a pairing removes its solver suggestions; the run itself stays. */
  @Test
  void solverSuggestionsFollowTheirPairing() {
    insertUser("scheduler9", "SCHEDULER", null);
    UUID user =
        jdbc.queryForObject("select id from users where username = 'scheduler9'", UUID.class);
    UUID crew = insertCrew("AD-9001", "COCKPIT", "CAPTAIN");
    UUID period = insertPeriod("2027-01", "2027-01-01", "2027-01-31");
    UUID pairing = insertPairing(period, "P-1", "2027-01-15T01:00:00Z", "2027-01-15T05:00:00Z");
    UUID run =
        jdbc.queryForObject(
            "insert into solver_runs (roster_period_id, requested_by, status)"
                + " values (?, ?, 'SUCCEEDED') returning id",
            UUID.class,
            period,
            user);
    jdbc.update(
        "insert into solver_suggestions (solver_run_id, pairing_id, crew_member_id, position,"
            + " slot_no) values (?, ?, ?, 'CAPTAIN', 1)",
        run,
        pairing,
        crew);

    jdbc.update("delete from pairings where id = ?", pairing);

    assertThat(jdbc.queryForObject("select count(*) from solver_suggestions", Integer.class))
        .isZero();
    assertThat(jdbc.queryForObject("select count(*) from solver_runs", Integer.class)).isOne();
  }

  /** V11: an assignment is offered in at most one open swap request. */
  @Test
  void onlyOneOpenSwapRequestPerAssignment() {
    UUID crew = insertCrew("AD-9001", "COCKPIT", "CAPTAIN");
    UUID target = insertCrew("AD-9002", "COCKPIT", "CAPTAIN");
    UUID period = insertPeriod("2027-01", "2027-01-01", "2027-01-31");
    UUID pairing = insertPairing(period, "P-1", "2027-01-15T01:00:00Z", "2027-01-15T05:00:00Z");
    UUID assignment =
        insertAssignment(pairing, crew, 1, "2027-01-15T01:00:00Z", "2027-01-15T05:00:00Z");
    String insert =
        """
        insert into swap_requests (requester_assignment_id, requester_crew_member_id,
                                   target_crew_member_id, status, expires_at)
        values (?, ?, ?, ?, timestamptz '2027-01-13T01:00:00Z')
        """;
    jdbc.update(insert, assignment, crew, target, "REJECTED");
    jdbc.update(insert, assignment, crew, target, "PENDING_PEER");

    assertThatThrownBy(() -> jdbc.update(insert, assignment, crew, target, "PENDING_SCHEDULER"))
        .satisfies(e -> assertThat(sqlState(e)).isEqualTo(UNIQUE_VIOLATION))
        .hasMessageContaining("ux_swap_requests_open_assignment");
  }

  /** V12: a swap request names its requester and goes away with the assignments it names. */
  @Test
  void swapRequestsFollowTheirAssignments() {
    UUID crew = insertCrew("AD-9001", "COCKPIT", "CAPTAIN");
    UUID target = insertCrew("AD-9002", "COCKPIT", "CAPTAIN");
    UUID period = insertPeriod("2027-01", "2027-01-01", "2027-01-31");
    UUID pairing = insertPairing(period, "P-1", "2027-01-15T01:00:00Z", "2027-01-15T05:00:00Z");
    UUID other = insertPairing(period, "P-2", "2027-01-16T01:00:00Z", "2027-01-16T05:00:00Z");
    UUID requested =
        insertAssignment(pairing, crew, 1, "2027-01-15T01:00:00Z", "2027-01-15T05:00:00Z");
    UUID counter =
        insertAssignment(other, target, 1, "2027-01-16T01:00:00Z", "2027-01-16T05:00:00Z");
    String insert =
        """
        insert into swap_requests (requester_assignment_id, requester_crew_member_id,
                                   target_crew_member_id, counter_assignment_id, status, expires_at)
        values (?, ?, ?, ?, 'APPROVED', timestamptz '2027-01-13T01:00:00Z')
        """;

    assertThatThrownBy(() -> jdbc.update(insert, requested, null, target, counter))
        .satisfies(e -> assertThat(sqlState(e)).isEqualTo("23502"));
    jdbc.update(insert, requested, crew, target, counter);
    jdbc.update("delete from assignments where id = ?", counter);

    assertThat(jdbc.queryForObject("select count(*) from swap_requests", Integer.class)).isZero();
  }

  @Test
  void overlappingRosterPeriodsAreRejected() {
    insertPeriod("2027-01", "2027-01-01", "2027-01-31");

    assertThatThrownBy(() -> insertPeriod("2027-01b", "2027-01-31", "2027-02-27"))
        .satisfies(e -> assertThat(sqlState(e)).isEqualTo(EXCLUSION_VIOLATION));
    insertPeriod("2027-02", "2027-02-01", "2027-02-28");
  }

  /** V14 (ADR 0002 butir 89): the copied actor role is one of the user roles, or empty. */
  @Test
  void auditActorRoleIsAUserRoleOrEmpty() {
    String insert =
        "insert into audit_events (actor_role, action, entity_type, entity_id)"
            + " values (?, 'PERIOD_CREATED', 'ROSTER_PERIOD', gen_random_uuid())";
    jdbc.update(insert, "SCHEDULER");
    jdbc.update(insert, (Object) null);
    assertThatThrownBy(() -> jdbc.update(insert, "PILOT"))
        .satisfies(e -> assertThat(sqlState(e)).isEqualTo(CHECK_VIOLATION));
  }

  @Test
  void auditEventsCannotBeUpdatedOrDeleted() {
    UUID id =
        jdbc.queryForObject(
            """
            insert into audit_events (action, entity_type, entity_id)
            values ('PERIOD_CREATED', 'ROSTER_PERIOD', gen_random_uuid()) returning id
            """,
            UUID.class);

    assertThatThrownBy(() -> jdbc.update("update audit_events set action = 'X' where id = ?", id))
        .hasMessageContaining("append-only");
    assertThatThrownBy(() -> jdbc.update("delete from audit_events where id = ?", id))
        .hasMessageContaining("append-only");
    assertThat(jdbc.queryForObject("select action from audit_events", String.class))
        .isEqualTo("PERIOD_CREATED");
  }

  @Test
  void flightRouteAndTimesAreChecked() {
    UUID period = insertPeriod("2027-01", "2027-01-01", "2027-01-31");
    UUID airport = insertAirportIfMissing();
    UUID type = insertAircraftType("Z999");

    assertThatThrownBy(
            () ->
                jdbc.update(
                    """
                    insert into flights (roster_period_id, flight_no, origin_id, destination_id,
                                         sched_departure, sched_arrival, aircraft_type_id)
                    values (?, 'AD1', ?, ?, timestamptz '2027-01-05T00:00:00Z',
                            timestamptz '2027-01-05T01:00:00Z', ?)
                    """,
                    period,
                    airport,
                    airport,
                    type))
        .satisfies(e -> assertThat(sqlState(e)).isEqualTo(CHECK_VIOLATION));
  }

  @Test
  void hibernateValidatesTheSchema() {
    // The context only starts when ddl-auto=validate accepts every entity mapping.
    assertThat(entityManagerFactory.isOpen()).isTrue();
  }

  @Test
  void btreeGistExtensionIsInstalled() {
    Integer count =
        jdbc.queryForObject(
            "select count(*) from pg_extension where extname = 'btree_gist'", Integer.class);
    assertThat(count).isEqualTo(1);
  }

  @Test
  void overlappingAbsencesOfOneCrewMemberAreRejected() {
    UUID crew = insertCrew("AD-9001", "COCKPIT", "CAPTAIN");
    insertAbsence(crew, "2027-01-10", "2027-01-14");

    assertThatThrownBy(() -> insertAbsence(crew, "2027-01-14", "2027-01-16"))
        .satisfies(e -> assertThat(sqlState(e)).isEqualTo(EXCLUSION_VIOLATION));
  }

  @Test
  void adjacentAbsencesAndOtherCrewAreAllowed() {
    UUID crew = insertCrew("AD-9001", "COCKPIT", "CAPTAIN");
    UUID other = insertCrew("AD-9002", "CABIN", "PURSER");
    insertAbsence(crew, "2027-01-10", "2027-01-14");

    insertAbsence(crew, "2027-01-15", "2027-01-16");
    insertAbsence(other, "2027-01-10", "2027-01-14");

    assertThat(jdbc.queryForObject("select count(*) from crew_absences", Integer.class))
        .isEqualTo(3);
  }

  @Test
  void positionMustMatchRoleGroup() {
    assertThatThrownBy(() -> insertCrew("AD-9001", "COCKPIT", "PURSER"))
        .satisfies(e -> assertThat(sqlState(e)).isEqualTo(CHECK_VIOLATION));
  }

  @Test
  void crewAccountMustLinkToCrewMemberAndOthersMustNot() {
    UUID crew = insertCrew("AD-9001", "CABIN", "FLIGHT_ATTENDANT");

    assertThatThrownBy(() -> insertUser("ad-9001", "CREW", null))
        .satisfies(e -> assertThat(sqlState(e)).isEqualTo(CHECK_VIOLATION));
    assertThatThrownBy(() -> insertUser("admin2", "ADMIN", crew))
        .satisfies(e -> assertThat(sqlState(e)).isEqualTo(CHECK_VIOLATION));

    insertUser("ad-9001", "CREW", crew);
    assertThatThrownBy(() -> insertUser("ad-9001b", "CREW", crew))
        .satisfies(e -> assertThat(sqlState(e)).isEqualTo(UNIQUE_VIOLATION));
  }

  @Test
  void usernameMustBeLowerCase() {
    assertThatThrownBy(() -> insertUser("Admin", "ADMIN", null))
        .satisfies(e -> assertThat(sqlState(e)).isEqualTo(CHECK_VIOLATION));
  }

  @Test
  void credentialAndQualificationRangesAreChecked() {
    UUID crew = insertCrew("AD-9001", "COCKPIT", "CAPTAIN");
    UUID type = insertAircraftType("Z999");

    assertThatThrownBy(
            () ->
                jdbc.update(
                    """
                    insert into crew_credentials (crew_member_id, type, valid_from, valid_until)
                    values (?, 'MEDICAL', date '2027-01-10', date '2027-01-10')
                    """,
                    crew))
        .satisfies(e -> assertThat(sqlState(e)).isEqualTo(CHECK_VIOLATION));
    assertThatThrownBy(
            () ->
                jdbc.update(
                    """
                    insert into crew_qualifications
                      (crew_member_id, aircraft_type_id, valid_from, valid_until)
                    values (?, ?, date '2027-01-10', date '2027-01-09')
                    """,
                    crew,
                    type))
        .satisfies(e -> assertThat(sqlState(e)).isEqualTo(CHECK_VIOLATION));
  }

  private UUID insertCrew(String employeeNo, String roleGroup, String position) {
    UUID airport = insertAirportIfMissing();
    return jdbc.queryForObject(
        """
        insert into crew_members
          (employee_no, full_name, role_group, position, base_airport_id, hired_on)
        values (?, 'Fiktif', ?, ?, ?, date '2020-01-01') returning id
        """,
        UUID.class,
        employeeNo,
        roleGroup,
        position,
        airport);
  }

  private UUID insertAirportIfMissing() {
    List<UUID> existing =
        jdbc.queryForList("select id from airports where iata_code = 'CGK'", UUID.class);
    if (!existing.isEmpty()) {
      return existing.getFirst();
    }
    return jdbc.queryForObject(
        """
        insert into airports (iata_code, name, city, timezone)
        values ('CGK', 'Bandara Fiktif', 'Tangerang', 'Asia/Jakarta') returning id
        """,
        UUID.class);
  }

  private UUID insertAircraftType(String code) {
    return jdbc.queryForObject(
        "insert into aircraft_types (code, name) values (?, 'Fiktif') returning id",
        UUID.class,
        code);
  }

  private UUID insertPeriod(String name, String start, String end) {
    return jdbc.queryForObject(
        """
        insert into roster_periods (name, start_date, end_date)
        values (?, cast(? as date), cast(? as date)) returning id
        """,
        UUID.class,
        name,
        start,
        end);
  }

  private UUID insertPairing(UUID period, String code, String start, String end) {
    UUID airport = insertAirportIfMissing();
    List<UUID> types =
        jdbc.queryForList("select id from aircraft_types where code = 'Z320'", UUID.class);
    UUID type = types.isEmpty() ? insertAircraftType("Z320") : types.getFirst();
    return jdbc.queryForObject(
        """
        insert into pairings (roster_period_id, code, base_airport_id, aircraft_type_id,
                              span_start, span_end)
        values (?, ?, ?, ?, cast(? as timestamptz), cast(? as timestamptz)) returning id
        """,
        UUID.class,
        period,
        code,
        airport,
        type,
        start,
        end);
  }

  private UUID insertAssignment(UUID pairing, UUID crew, int slot, String start, String end) {
    return jdbc.queryForObject(
        """
        insert into assignments (pairing_id, crew_member_id, position, slot_no, source,
                                 span_start, span_end)
        values (?, ?, 'CAPTAIN', ?, 'MANUAL', cast(? as timestamptz), cast(? as timestamptz))
        returning id
        """,
        UUID.class,
        pairing,
        crew,
        slot,
        start,
        end);
  }

  private void insertAbsence(UUID crew, String start, String end) {
    jdbc.update(
        """
        insert into crew_absences (crew_member_id, type, start_date, end_date)
        values (?, 'ANNUAL_LEAVE', cast(? as date), cast(? as date))
        """,
        crew,
        start,
        end);
  }

  private void insertUser(String username, String role, UUID crew) {
    jdbc.update(
        "insert into users (username, password_hash, role, crew_member_id) values (?, 'x', ?, ?)",
        username,
        role,
        crew);
  }

  private static String sqlState(Throwable e) {
    Throwable cause = e;
    while (cause != null) {
      if (cause instanceof SQLException sql && sql.getSQLState() != null) {
        return sql.getSQLState();
      }
      cause = cause.getCause();
    }
    throw new AssertionError("No SQLException in chain of " + e, e);
  }
}
