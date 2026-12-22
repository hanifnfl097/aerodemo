package com.aerodemo.roster.api.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.RosterFixtures;
import com.aerodemo.roster.persistence.rules.RuleInputLoader;
import com.aerodemo.roster.persistence.rules.RuleSettings;
import com.aerodemo.roster.rules.FlightTimes;
import com.aerodemo.roster.rules.Leg;
import com.aerodemo.roster.rules.RosterSnapshot;
import com.aerodemo.roster.rules.RulesConfig;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * PRD 13.6 limits and the M4 Definition of Done: the numbers of {@code /limits} equal what the
 * engine computes from its own period input, and plain SQL sums for the calendar windows.
 */
class LimitsIT extends RosterFixtures {

  @Autowired private RuleInputLoader loader;
  @Autowired private RuleSettings settings;

  @Override
  protected boolean keepSeededAssignments() {
    return true;
  }

  /** The day AD-1003's last January duty ends, in the calendar zone: the 7-day window is busy. */
  private LocalDate busyDay(UUID crew) {
    Instant lastEnd =
        jdbc.queryForObject(
                "select max(a.span_end) from assignments a join pairings p on p.id = a.pairing_id"
                    + " where a.crew_member_id = ? and p.status = 'ACTIVE'",
                java.sql.Timestamp.class,
                crew)
            .toInstant();
    return lastEnd.atZone(settings.zone()).toLocalDate();
  }

  private String limits(String user, String path) throws Exception {
    return body(mockMvc.perform(as(user, get(path))).andExpect(status().isOk()).andReturn());
  }

  private static long used(String body, String code) {
    List<Number> values = JsonPath.read(body, "$.limits[?(@.code == '" + code + "')].usedMinutes");
    assertThat(values).as(code).hasSize(1);
    return values.getFirst().longValue();
  }

  @Test
  void numbersMatchTheEngineAndSql() throws Exception {
    UUID crew = crewId("AD-1003");
    LocalDate asOf = busyDay(crew);
    ZoneId zone = settings.zone();
    RulesConfig config = settings.config();
    Instant end = asOf.plusDays(1).atStartOfDay(zone).toInstant();

    String body = limits(SCHEDULER, "/api/v1/crew-members/" + crew + "/limits?asOf=" + asOf);

    // Engine: the legs of the crew member in the snapshot the rules validate the period with.
    RosterSnapshot snapshot = loader.load(periodId(), List.of(crew), List.of(), zone);
    List<Leg> legs =
        snapshot.assignments().stream()
            .filter(a -> a.crewId().equals(crew))
            .flatMap(a -> snapshot.pairings().get(a.pairingId()).legs().stream())
            .toList();
    assertThat(used(body, "FLIGHT_TIME_24H"))
        .isEqualTo(FlightTimes.in(legs, end.minus(Duration.ofHours(24)), end).toMinutes());
    long sevenDays = FlightTimes.in(legs, end.minus(Duration.ofDays(7)), end).toMinutes();
    assertThat(sevenDays).as("the chosen day has flying in its 7 days").isPositive();
    assertThat(used(body, "FLIGHT_TIME_7D")).isEqualTo(sevenDays);

    // SQL: calendar month and year by departure, plus the year's baseline.
    String byDeparture =
        """
        select coalesce(sum(extract(epoch from f.sched_arrival - f.sched_departure) / 60), 0)
        from assignments a join pairings p on p.id = a.pairing_id and p.status = 'ACTIVE'
        join pairing_legs pl on pl.pairing_id = p.id join flights f on f.id = pl.flight_id
        where a.crew_member_id = ?
          and (f.sched_departure at time zone 'Asia/Jakarta') >= ?::timestamp
          and (f.sched_departure at time zone 'Asia/Jakarta') < ?::timestamp
        """;
    long month =
        jdbc.queryForObject(byDeparture, Number.class, crew, "2027-01-01", "2027-02-01")
            .longValue();
    long baseline =
        jdbc
            .queryForList(
                "select flight_minutes from crew_hour_baselines"
                    + " where crew_member_id = ? and calendar_year = 2027",
                Integer.class,
                crew)
            .stream()
            .mapToLong(Integer::longValue)
            .sum();
    long year =
        jdbc.queryForObject(byDeparture, Number.class, crew, "2027-01-01", "2028-01-01").longValue()
            + baseline;
    assertThat(used(body, "FLIGHT_TIME_MONTH")).isEqualTo(month).isPositive();
    assertThat(used(body, "FLIGHT_TIME_YEAR")).isEqualTo(year);

    // Limits from roster.rules.*, remaining = limit - used, windows as PRD 13.6.
    Map<String, Duration> configured =
        Map.of(
            "FLIGHT_TIME_24H", config.flightTime().max24h(),
            "FLIGHT_TIME_7D", config.flightTime().max7d(),
            "FLIGHT_TIME_MONTH", config.flightTime().maxCalendarMonth(),
            "FLIGHT_TIME_YEAR", config.flightTime().maxCalendarYear());
    List<Map<String, Object>> rows = JsonPath.read(body, "$.limits");
    assertThat(rows).hasSize(4);
    for (Map<String, Object> row : rows) {
      long limit = configured.get((String) row.get("code")).toMinutes();
      assertThat(((Number) row.get("limitMinutes")).longValue()).isEqualTo(limit);
      assertThat(((Number) row.get("remainingMinutes")).longValue())
          .isEqualTo(limit - ((Number) row.get("usedMinutes")).longValue());
    }
    assertThat(JsonPath.<List<String>>read(body, "$.limits[*].label"))
        .containsExactly(
            "Jam terbang 24 jam",
            "Jam terbang 7 hari",
            "Jam terbang bulan Januari 2027",
            "Jam terbang tahun 2027");
    assertThat(
            JsonPath.<List<String>>read(body, "$.limits[?(@.code == 'FLIGHT_TIME_7D')].windowEnd"))
        .containsExactly(end.toString());
    assertThat(
            JsonPath.<List<String>>read(
                body, "$.limits[?(@.code == 'FLIGHT_TIME_MONTH')].windowStart"))
        .containsExactly("2026-12-31T17:00:00Z");
    assertThat((Boolean) JsonPath.read(body, "$.applicable")).isTrue();
  }

  /** Crew count released periods only; staff count DRAFT too. */
  @Test
  void crewViewCountsOnlyReleasedPeriods() throws Exception {
    UUID crew = crewId("AD-1003");
    LocalDate asOf = busyDay(crew);
    String staff = limits(ADMIN, "/api/v1/crew-members/" + crew + "/limits?asOf=" + asOf);
    String draft = limits(CREW, "/api/v1/me/limits?asOf=" + asOf);
    assertThat(used(draft, "FLIGHT_TIME_7D")).isZero();
    assertThat(used(draft, "FLIGHT_TIME_MONTH")).isZero();

    setPeriodStatus("PUBLISHED");
    String published = limits(CREW, "/api/v1/me/limits?asOf=" + asOf);
    assertThat(JsonPath.<Object>read(published, "$.limits"))
        .isEqualTo(JsonPath.read(staff, "$.limits"));
  }

  @Test
  void cabinCrewHaveNoFlightTimeLimits() throws Exception {
    UUID cabin =
        jdbc.queryForObject(
            "select id from crew_members where role_group = 'CABIN' order by employee_no limit 1",
            UUID.class);
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/crew-members/" + cabin + "/limits")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applicable").value(false))
        .andExpect(jsonPath("$.limits.length()").value(0));
  }

  /** Without asOf: today in the calendar zone (clock: 5 January 2027, 10:15 WIB). */
  @Test
  void asOfDefaultsToToday() throws Exception {
    mockMvc
        .perform(as(CREW, get("/api/v1/me/limits")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.asOf").value("2027-01-05"))
        .andExpect(jsonPath("$.crewMemberId").value(crewId("AD-1003").toString()));
    mockMvc
        .perform(as(CREW, get("/api/v1/me/limits?asOf=kemarin")))
        .andExpect(status().isBadRequest());
  }
}
