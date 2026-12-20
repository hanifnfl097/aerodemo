package com.aerodemo.roster.persistence.demo;

import static org.assertj.core.api.Assertions.assertThat;

import com.aerodemo.roster.testsupport.DatabaseCleaner;
import com.aerodemo.roster.testsupport.persistence.PersistenceIntegrationTest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** PRD 19, stage 1: the demo seed is complete, deterministic and holds scenarios T3 to T5. */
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
          """);

  @Autowired DemoDataSeeder seeder;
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
