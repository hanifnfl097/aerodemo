package com.aerodemo.roster.persistence.demo;

import static com.aerodemo.roster.persistence.demo.DemoDataConstants.PERIOD_END;
import static com.aerodemo.roster.persistence.demo.DemoDataConstants.PERIOD_START;
import static org.assertj.core.api.Assertions.assertThat;

import com.aerodemo.roster.persistence.rules.RuleInputLoader;
import com.aerodemo.roster.persistence.rules.RuleSettings;
import com.aerodemo.roster.rules.PairingLegRules;
import com.aerodemo.roster.rules.Severity;
import com.aerodemo.roster.rules.ValidationReport;
import com.aerodemo.roster.testsupport.DatabaseCleaner;
import com.aerodemo.roster.testsupport.persistence.PersistenceIntegrationTest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * PRD 19, stages 1 to 3: the demo seed is complete, deterministic, holds the crew data of T3 to T5,
 * the 59 pairings of period 2027-01 including the 23 golden-scenario pairings, and initial
 * assignments that leave the period in the documented starting state.
 */
@PersistenceIntegrationTest
class DemoDataSeederIT {

  /** Business columns only: ids, timestamps and password hashes legitimately differ per run. */
  private static final List<String> SUMMARY_QUERIES =
      List.of(
          "select iata_code, icao_code, name, city, timezone from airports order by iata_code",
          """
          select t.code, t.name, c.position, c.required_count
          from aircraft_types t join aircraft_type_complements c on c.aircraft_type_id = t.id
          order by t.code, c.position
          """,
          """
          select c.employee_no, c.full_name, c.role_group, c.position, a.iata_code, c.status,
                 c.hired_on
          from crew_members c join airports a on a.id = c.base_airport_id
          order by c.employee_no
          """,
          """
          select c.employee_no, t.code, q.valid_from, q.valid_until
          from crew_qualifications q
          join crew_members c on c.id = q.crew_member_id
          join aircraft_types t on t.id = q.aircraft_type_id
          order by c.employee_no, t.code, q.valid_from
          """,
          """
          select c.employee_no, k.type, k.valid_from, k.valid_until, k.reference_no
          from crew_credentials k join crew_members c on c.id = k.crew_member_id
          order by c.employee_no, k.type
          """,
          """
          select c.employee_no, a.type, a.start_date, a.end_date, a.note
          from crew_absences a join crew_members c on c.id = a.crew_member_id
          order by c.employee_no, a.start_date
          """,
          """
          select u.username, u.role, c.employee_no, u.enabled
          from users u left join crew_members c on c.id = u.crew_member_id
          order by u.username
          """,
          "select name, start_date, end_date, status from roster_periods order by name",
          """
          select f.flight_no, o.iata_code, d.iata_code, f.sched_departure, f.sched_arrival,
                 t.code, f.status
          from flights f
          join airports o on o.id = f.origin_id
          join airports d on d.id = f.destination_id
          join aircraft_types t on t.id = f.aircraft_type_id
          order by f.flight_no
          """,
          """
          select p.code, b.iata_code, p.span_start, p.span_end, p.status, l.leg_no, l.duty_no,
                 f.flight_no
          from pairings p
          join airports b on b.id = p.base_airport_id
          join pairing_legs l on l.pairing_id = p.id
          join flights f on f.id = l.flight_id
          order by p.code, l.leg_no
          """,
          """
          select p.code, a.position, a.slot_no, c.employee_no, a.source, a.span_start, a.span_end
          from assignments a
          join pairings p on p.id = a.pairing_id
          join crew_members c on c.id = a.crew_member_id
          order by p.code, a.position, a.slot_no
          """);

  /** The two limits of PRD 7.4 as configured: 30 min turnaround, 10h30 layover (ADR item 39). */
  private static final PairingLegRules.Limits PRD_LIMITS =
      new PairingLegRules.Limits(Duration.ofMinutes(30), Duration.ofMinutes(630));

  @Autowired DemoDataSeeder seeder;
  @Autowired RuleInputLoader loader;
  @Autowired RuleSettings rules;
  @Autowired JdbcTemplate jdbc;
  @Autowired DatabaseCleaner cleaner;

  @BeforeEach
  void clean() {
    cleaner.truncateAll();
  }

  @Test
  void seedsEveryEntityInTheDocumentedAmounts() {
    seeder.seed();

    assertThat(count("airports")).isEqualTo(DemoDataConstants.AIRPORTS);
    assertThat(count("aircraft_types")).isEqualTo(DemoDataConstants.AIRCRAFT_TYPES);
    assertThat(count("aircraft_type_complements")).isEqualTo(DemoDataConstants.COMPLEMENT_ROWS);
    assertThat(count("crew_members")).isEqualTo(DemoDataConstants.CREW_MEMBERS);
    assertThat(count("crew_qualifications")).isEqualTo(DemoDataConstants.QUALIFICATIONS);
    assertThat(count("crew_credentials")).isEqualTo(DemoDataConstants.CREDENTIALS);
    assertThat(count("crew_absences")).isEqualTo(DemoDataConstants.ABSENCES);
    assertThat(count("users")).isEqualTo(DemoDataConstants.USERS);
    assertThat(count("roster_periods")).isEqualTo(DemoDataConstants.PERIODS);
    assertThat(count("pairings")).isEqualTo(DemoDataConstants.PAIRINGS).isEqualTo(59);
    assertThat(count("flights")).isEqualTo(DemoDataConstants.FLIGHTS);
    assertThat(count("pairing_legs")).isEqualTo(DemoDataConstants.FLIGHTS);
    assertThat(count("assignments"))
        .isEqualTo(DemoDataConstants.ASSIGNMENTS)
        .isEqualTo(22 * 6 + 14);
  }

  /**
   * PRD 19 "Keadaan awal": validating the whole period finds no ERROR; the only warnings are the
   * near-limit week of the T1 captain and the pairings left without crew.
   */
  @Test
  void initialRosterHoldsNoErrorAndOnlyTheDocumentedWarnings() {
    seeder.seed();

    ValidationReport report = validatePeriod();

    assertThat(report.violations()).noneMatch(v -> v.severity() == Severity.ERROR);
    assertThat(report.violations())
        .allMatch(
            v ->
                v.code().equals("COMPLEMENT_INCOMPLETE")
                    || (v.code().equals("LIMIT_NEARLY_REACHED")
                        && DemoDataConstants.T1_CREW.equals(v.employeeNo())));
    assertThat(report.violations())
        .anyMatch(
            v -> v.code().equals("LIMIT_NEARLY_REACHED") && v.params().get("ruleId").equals("R02"));
  }

  /** Filled regular pairings are complete; every other pairing reports its missing seats. */
  @Test
  void onlyTheUnfilledPairingsAreIncomplete() {
    seeder.seed();

    List<String> incomplete =
        validatePeriod().violations().stream()
            .filter(v -> v.code().equals("COMPLEMENT_INCOMPLETE"))
            .map(v -> v.params().get("pairing"))
            .distinct()
            .toList();

    assertThat(incomplete)
        .hasSize(DemoDataConstants.PAIRINGS - DemoDataConstants.FILLED_REGULAR_PAIRINGS);
    for (int index = 0; index < DemoDataConstants.REGULAR_PAIRINGS; index++) {
      String code = String.format(DemoDataConstants.REGULAR_CODE_FORMAT, index + 1);
      assertThat(incomplete.contains(code))
          .as(code)
          .isNotEqualTo(DemoDataConstants.filledAtStart(index));
    }
  }

  /** Scenario crew hold their set-up assignments only; the pairings under test stay open. */
  @Test
  void scenarioCrewHoldOnlyTheirSetUpAssignments() {
    seeder.seed();

    List<String> scenarioRows =
        jdbc.queryForList(
            """
            select p.code || ' ' || c.employee_no || ' ' || a.position
            from assignments a
            join pairings p on p.id = a.pairing_id
            join crew_members c on c.id = a.crew_member_id
            where c.employee_no in ('AD-1001', 'AD-1003', 'AD-1007', 'AD-1009', 'AD-1010',
                                    'AD-1015', 'AD-1017')
               or p.code like 'P2701-T%'
            """,
            String.class);

    assertThat(scenarioRows)
        .containsExactlyInAnyOrderElementsOf(
            DemoDataConstants.SCENARIO_ASSIGNMENTS.stream()
                .map(a -> a.pairingCode() + " " + a.employeeNo() + " " + a.position())
                .toList());
  }

  @Test
  void assignmentsCopyThePairingSpan() {
    seeder.seed();

    assertThat(
            jdbc.queryForObject(
                """
                select count(*) from assignments a join pairings p on p.id = a.pairing_id
                where a.span_start <> p.span_start or a.span_end <> p.span_end
                """,
                Integer.class))
        .isZero();
  }

  private ValidationReport validatePeriod() {
    UUID periodId = jdbc.queryForObject("select id from roster_periods", UUID.class);
    return rules
        .engine()
        .validate(
            loader.load(periodId, Set.of(), Set.of(), rules.zone()),
            rules.config(),
            rules.zone(),
            Set.of());
  }

  @Test
  void periodIsJanuary2027InDraft() {
    seeder.seed();

    assertThat(jdbc.queryForMap("select name, start_date, end_date, status from roster_periods"))
        .containsEntry("name", DemoDataConstants.PERIOD_NAME)
        .containsEntry("start_date", java.sql.Date.valueOf(DemoDataConstants.PERIOD_START))
        .containsEntry("end_date", java.sql.Date.valueOf(DemoDataConstants.PERIOD_END))
        .containsEntry("status", "DRAFT");
  }

  @Test
  void regularPairingsFollowTheDocumentedMix() {
    seeder.seed();

    Map<String, Object> mix =
        jdbc.queryForMap(
            """
            select
              count(*) filter (where legs = 2 and duties = 1) as day_trips,
              count(*) filter (where legs = 2 and duties = 2) as overnights,
              count(*) filter (where legs = 4 and duties = 3) as three_days
            from (
              select p.id, count(*) as legs, count(distinct l.duty_no) as duties
              from pairings p join pairing_legs l on l.pairing_id = p.id
              where p.code not like 'P2701-T%'
              group by p.id) x
            """);
    assertThat(mix)
        .containsEntry("day_trips", (long) DemoDataConstants.DAY_TRIP_PAIRINGS)
        .containsEntry("overnights", (long) DemoDataConstants.OVERNIGHT_PAIRINGS)
        .containsEntry("three_days", (long) DemoDataConstants.THREE_DAY_PAIRINGS);
  }

  @Test
  void regularLegsDepartBetweenFiveAndTwentyWibAndStayInsideThePeriod() {
    seeder.seed();

    List<Map<String, Object>> legs =
        jdbc.queryForList(
            """
            select f.sched_departure, f.sched_arrival, p.code
            from flights f
            join pairing_legs l on l.flight_id = f.id
            join pairings p on p.id = l.pairing_id
            """);
    for (Map<String, Object> leg : legs) {
      ZonedDateTime departure = wib(leg.get("sched_departure"));
      ZonedDateTime arrival = wib(leg.get("sched_arrival"));
      assertThat(departure.toLocalDate()).isBetween(PERIOD_START, PERIOD_END);
      assertThat(arrival.toLocalDate()).isBetween(PERIOD_START, PERIOD_END);
      if (!leg.get("code").toString().startsWith("P2701-T")) {
        assertThat(departure.toLocalTime())
            .isBetween(
                DemoDataConstants.EARLIEST_REGULAR_DEPARTURE,
                DemoDataConstants.LATEST_REGULAR_DEPARTURE);
      }
    }
  }

  /** Every seeded pairing satisfies the leg rules of PRD 7.4 at their default limits. */
  @Test
  void everyPairingPassesTheLegRules() {
    seeder.seed();

    Map<String, List<PairingLegRules.LegDraft>> legsByCode = new java.util.TreeMap<>();
    Map<String, UUID> typeByCode = new java.util.HashMap<>();
    jdbc.query(
        """
        select p.code, p.aircraft_type_id as pairing_type, l.leg_no, l.duty_no,
               o.iata_code as origin, d.iata_code as destination, f.aircraft_type_id,
               f.sched_departure, f.sched_arrival
        from pairings p
        join pairing_legs l on l.pairing_id = p.id
        join flights f on f.id = l.flight_id
        join airports o on o.id = f.origin_id
        join airports d on d.id = f.destination_id
        """,
        rs -> {
          String code = rs.getString("code");
          typeByCode.put(code, rs.getObject("pairing_type", UUID.class));
          legsByCode
              .computeIfAbsent(code, c -> new java.util.ArrayList<>())
              .add(
                  new PairingLegRules.LegDraft(
                      rs.getInt("leg_no"),
                      rs.getInt("duty_no"),
                      rs.getString("origin"),
                      rs.getString("destination"),
                      rs.getObject("aircraft_type_id", UUID.class),
                      rs.getObject("sched_departure", OffsetDateTime.class).toInstant(),
                      rs.getObject("sched_arrival", OffsetDateTime.class).toInstant()));
        });

    assertThat(legsByCode).hasSize(DemoDataConstants.PAIRINGS);
    legsByCode.forEach(
        (code, legs) ->
            assertThat(
                    PairingLegRules.check(
                        DemoDataConstants.BASE_IATA, typeByCode.get(code), legs, PRD_LIMITS))
                .as(code)
                .isEmpty());
  }

  @Test
  void pairingSpanCopiesFirstDepartureAndLastArrival() {
    seeder.seed();

    Integer mismatches =
        jdbc.queryForObject(
            """
            select count(*) from pairings p
            where p.span_start <> (select min(f.sched_departure) from pairing_legs l
                                   join flights f on f.id = l.flight_id where l.pairing_id = p.id)
               or p.span_end <> (select max(f.sched_arrival) from pairing_legs l
                                 join flights f on f.id = l.flight_id where l.pairing_id = p.id)
            """,
            Integer.class);
    assertThat(mismatches).isZero();
  }

  @Test
  void scenarioPairingsMatchTheGoldenTable() {
    seeder.seed();

    assertThat(
            jdbc.queryForList(
                "select code from pairings where code like 'P2701-T%' order by code", String.class))
        .containsExactlyElementsOf(
            DemoDataConstants.SCENARIO_PAIRING_CODES.stream().sorted().toList());

    // T1: five 5h30 round trips 4-8 Jan leaving 07:00 (cockpit report 06:00); T1-6 4h on 9 Jan.
    for (int i = 1; i <= 5; i++) {
      assertThat(flightMinutes("P2701-T1-" + i)).isEqualTo(330);
      assertThat(span("P2701-T1-" + i).getFirst())
          .isEqualTo(LocalDateTime.of(2027, 1, 3 + i, 7, 0));
    }
    assertThat(flightMinutes("P2701-T1-6")).isEqualTo(240);
    // T2: A arrives 21:30 (release 22:00); B 07:30-16:30 (report 06:15, release 17:00);
    // C departs 03:15 (cabin report 02:00).
    assertThat(span("P2701-T2-A").getLast()).isEqualTo(LocalDateTime.of(2027, 1, 6, 21, 30));
    assertThat(span("P2701-T2-B"))
        .containsExactly(LocalDateTime.of(2027, 1, 7, 7, 30), LocalDateTime.of(2027, 1, 7, 16, 30));
    assertThat(span("P2701-T2-C").getFirst()).isEqualTo(LocalDateTime.of(2027, 1, 8, 3, 15));
    // T3: A ends 12 Jan, B ends 22 Jan.
    assertThat(span("P2701-T3-A").getLast().toLocalDate()).isEqualTo(LocalDate.of(2027, 1, 12));
    assertThat(span("P2701-T3-B").getLast().toLocalDate()).isEqualTo(LocalDate.of(2027, 1, 22));
    // T4 on 13 Jan, T5 on 6 Jan.
    assertThat(span("P2701-T4-1").getFirst().toLocalDate()).isEqualTo(LocalDate.of(2027, 1, 13));
    assertThat(span("P2701-T5-1").getFirst().toLocalDate()).isEqualTo(LocalDate.of(2027, 1, 6));
    // T6: A 08:00-12:00 and B 10:00-14:00 on 15 Jan.
    assertThat(span("P2701-T6-A"))
        .containsExactly(LocalDateTime.of(2027, 1, 15, 8, 0), LocalDateTime.of(2027, 1, 15, 12, 0));
    assertThat(span("P2701-T6-B"))
        .containsExactly(
            LocalDateTime.of(2027, 1, 15, 10, 0), LocalDateTime.of(2027, 1, 15, 14, 0));
    // T7: four 2-hour legs in one duty, 05:00 to 18:15 on 18 Jan.
    assertThat(span("P2701-T7-1"))
        .containsExactly(
            LocalDateTime.of(2027, 1, 18, 5, 0), LocalDateTime.of(2027, 1, 18, 18, 15));
    assertThat(flightMinutes("P2701-T7-1")).isEqualTo(480);
    assertThat(
            jdbc.queryForObject(
                """
                select count(*) from pairing_legs l join pairings p on p.id = l.pairing_id
                where p.code = 'P2701-T7-1' and l.duty_no = 1
                """,
                Integer.class))
        .isEqualTo(4);
    // T8: seven round trips 1-7 Jan, 08:15-14:30 (cabin report 07:00, release 15:00).
    for (int day = 1; day <= 7; day++) {
      assertThat(span("P2701-T8-" + day))
          .containsExactly(
              LocalDateTime.of(2027, 1, day, 8, 15), LocalDateTime.of(2027, 1, day, 14, 30));
    }
  }

  private List<LocalDateTime> span(String code) {
    Map<String, Object> row =
        jdbc.queryForMap("select span_start, span_end from pairings where code = ?", code);
    return List.of(
        wib(row.get("span_start")).toLocalDateTime(), wib(row.get("span_end")).toLocalDateTime());
  }

  private long flightMinutes(String code) {
    return jdbc.queryForObject(
            """
        select sum(extract(epoch from f.sched_arrival - f.sched_departure)) / 60
        from pairings p join pairing_legs l on l.pairing_id = p.id
        join flights f on f.id = l.flight_id where p.code = ?
        """,
            Number.class,
            code)
        .longValue();
  }

  private static ZonedDateTime wib(Object timestamp) {
    Instant instant =
        timestamp instanceof OffsetDateTime odt
            ? odt.toInstant()
            : ((java.sql.Timestamp) timestamp).toInstant();
    return instant.atZone(DemoDataConstants.SEED_ZONE);
  }

  /** ADR 0002: reserve crew AD-1031 onwards, at the base, without initial duties or leave. */
  @Test
  void reserveCrewFollowTheCoreCrewWithoutDutiesOrLeave() {
    seeder.seed();

    List<String> positions =
        jdbc.queryForList(
            "select position from crew_members where employee_no > 'AD-1030' order by employee_no",
            String.class);
    assertThat(positions)
        .containsExactlyElementsOf(
            DemoDataConstants.RESERVE_POSITIONS.stream().map(Enum::name).toList());
    assertThat(
            jdbc.queryForObject(
                """
                select count(*) from crew_members m
                 where m.employee_no > 'AD-1030'
                   and (exists (select 1 from assignments a where a.crew_member_id = m.id)
                        or exists (select 1 from crew_absences b where b.crew_member_id = m.id)
                        or not exists (select 1 from crew_qualifications q
                                        where q.crew_member_id = m.id)
                        or not exists (select 1 from users u where u.crew_member_id = m.id))
                """,
                Integer.class))
        .isZero();
  }

  @Test
  void crewFollowsTheDocumentedPositionsAndBase() {
    seeder.seed();

    Map<String, Object> positions =
        jdbc.queryForMap(
            """
            select
              count(*) filter (where position = 'CAPTAIN') as captains,
              count(*) filter (where position = 'FIRST_OFFICER') as first_officers,
              count(*) filter (where position = 'PURSER') as pursers,
              count(*) filter (where position = 'FLIGHT_ATTENDANT') as attendants,
              count(distinct base_airport_id) as bases
            from crew_members
            where employee_no <= 'AD-1030'
            """);
    assertThat(positions)
        .containsEntry("captains", 6L)
        .containsEntry("first_officers", 6L)
        .containsEntry("pursers", 4L)
        .containsEntry("attendants", 14L)
        .containsEntry("bases", 1L);
    assertThat(
            jdbc.queryForObject(
                "select position from crew_members where employee_no = 'AD-1006'", String.class))
        .isEqualTo("CAPTAIN");
    assertThat(
            jdbc.queryForObject(
                "select position from crew_members where employee_no = 'AD-1017'", String.class))
        .isEqualTo("FLIGHT_ATTENDANT");
  }

  @Test
  void scenarioCrewDataIsInPlace() {
    seeder.seed();

    // T3: medical of AD-1007 ends 20 January 2027.
    assertThat(
            jdbc.queryForObject(
                """
                select k.valid_until from crew_credentials k
                join crew_members c on c.id = k.crew_member_id
                where c.employee_no = ? and k.type = 'MEDICAL'
                """,
                LocalDate.class,
                DemoDataConstants.T3_CREW))
        .isEqualTo(DemoDataConstants.T3_MEDICAL_VALID_UNTIL);

    // T4: AD-1009 on annual leave 12 to 14 January 2027.
    assertThat(
            jdbc.queryForMap(
                """
                select a.type, a.start_date, a.end_date from crew_absences a
                join crew_members c on c.id = a.crew_member_id
                where c.employee_no = ?
                """,
                DemoDataConstants.T4_CREW))
        .containsEntry("type", "ANNUAL_LEAVE")
        .containsEntry("start_date", java.sql.Date.valueOf(DemoDataConstants.T4_LEAVE_START))
        .containsEntry("end_date", java.sql.Date.valueOf(DemoDataConstants.T4_LEAVE_END));

    // T5: the A320 rating of AD-1010 starts 10 January 2027; everyone else since 2020.
    assertThat(
            jdbc.queryForObject(
                """
                select q.valid_from from crew_qualifications q
                join crew_members c on c.id = q.crew_member_id
                where c.employee_no = ?
                """,
                LocalDate.class,
                DemoDataConstants.T5_CREW))
        .isEqualTo(DemoDataConstants.T5_QUALIFICATION_FROM);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from crew_qualifications where valid_from = date '2020-01-01'",
                Integer.class))
        .isEqualTo(DemoDataConstants.CREW_MEMBERS - 1);
  }

  @Test
  void randomLeaveNeverLandsOnScenarioCrew() {
    seeder.seed();

    List<String> onLeave =
        jdbc.queryForList(
            """
            select c.employee_no from crew_absences a
            join crew_members c on c.id = a.crew_member_id
            where c.employee_no <> ?
            """,
            String.class,
            DemoDataConstants.T4_CREW);

    assertThat(onLeave).hasSize(DemoDataConstants.RANDOM_ANNUAL_LEAVES);
    assertThat(onLeave).doesNotContainAnyElementsOf(DemoDataConstants.SCENARIO_CREW);
  }

  @Test
  void nonScenarioCredentialsExpireInsideTheDocumentedWindow() {
    seeder.seed();

    Map<String, Object> range =
        jdbc.queryForMap(
            """
            select min(k.valid_until) as earliest, max(k.valid_until) as latest
            from crew_credentials k join crew_members c on c.id = k.crew_member_id
            where not (c.employee_no = ? and k.type = 'MEDICAL')
            """,
            DemoDataConstants.T3_CREW);

    assertThat(((java.sql.Date) range.get("earliest")).toLocalDate())
        .isAfterOrEqualTo(DemoDataConstants.CREDENTIAL_EXPIRY_FROM);
    assertThat(((java.sql.Date) range.get("latest")).toLocalDate())
        .isBeforeOrEqualTo(DemoDataConstants.CREDENTIAL_EXPIRY_TO);
  }

  @Test
  void seedingTwiceProducesIdenticalData() {
    seeder.seed();
    String first = summaryHash();

    cleaner.truncateAll();
    seeder.seed();

    assertThat(summaryHash()).isEqualTo(first);
  }

  @Test
  void seedIfEmptyDoesNothingWhenCrewExists() {
    assertThat(seeder.seedIfEmpty()).isTrue();
    assertThat(seeder.seedIfEmpty()).isFalse();
    assertThat(count("crew_members")).isEqualTo(DemoDataConstants.CREW_MEMBERS);
  }

  private int count(String table) {
    return jdbc.queryForObject("select count(*) from " + table, Integer.class);
  }

  private String summaryHash() {
    StringBuilder all = new StringBuilder();
    SUMMARY_QUERIES.forEach(q -> all.append(jdbc.queryForList(q)).append('\n'));
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256")
              .digest(all.toString().getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
