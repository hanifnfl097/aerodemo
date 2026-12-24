package com.aerodemo.roster.api.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.RosterFixtures;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** PRD 13.6 schedule: own data, released periods for crew, every period for staff. */
class ScheduleIT extends RosterFixtures {

  private static final String JANUARY = "?from=2027-01-01&to=2027-01-31";

  @Override
  protected boolean keepSeededAssignments() {
    return true;
  }

  private String schedule(String user, String path) throws Exception {
    return body(mockMvc.perform(as(user, get(path))).andExpect(status().isOk()).andReturn());
  }

  /** Pairing codes of AD-1003's assignments on active pairings in January, by start. */
  private List<String> expectedCodes() {
    return jdbc.queryForList(
        """
        select p.code from assignments a join pairings p on p.id = a.pairing_id
        where a.crew_member_id = ? and p.status = 'ACTIVE'
        order by p.span_start
        """,
        String.class,
        crewId("AD-1003"));
  }

  @Test
  void crewSeeOnlyReleasedPeriods() throws Exception {
    String draft = schedule(CREW, "/api/v1/me/schedule" + JANUARY);
    assertThat(JsonPath.<List<Object>>read(draft, "$.items")).isEmpty();

    setPeriodStatus("PUBLISHED");
    String published = schedule(CREW, "/api/v1/me/schedule" + JANUARY);
    assertThat(JsonPath.<List<String>>read(published, "$.items[*].pairingCode"))
        .isNotEmpty()
        .containsExactlyElementsOf(expectedCodes());

    setPeriodStatus("ARCHIVED");
    assertThat(
            JsonPath.<List<String>>read(
                schedule(CREW, "/api/v1/me/schedule" + JANUARY), "$.items[*].pairingCode"))
        .containsExactlyElementsOf(expectedCodes());
  }

  @Test
  void staffSeeDraftPeriodsToo() throws Exception {
    String path = "/api/v1/crew-members/" + crewId("AD-1003") + "/schedule" + JANUARY;
    for (String staff : List.of(ADMIN, SCHEDULER)) {
      assertThat(JsonPath.<List<String>>read(schedule(staff, path), "$.items[*].pairingCode"))
          .containsExactlyElementsOf(expectedCodes());
    }
  }

  /** The example of PRD 13.6: duties with report, release, FDP and flight time, then legs. */
  @Test
  void itemsCarryDutiesAndLegsAsTheRulesSeeThem() throws Exception {
    setPeriodStatus("PUBLISHED");
    String body = schedule(CREW, "/api/v1/me/schedule" + JANUARY);
    Map<String, Object> item = JsonPath.read(body, "$.items[0]");
    String code = (String) item.get("pairingCode");

    UUID assignment =
        jdbc.queryForObject(
            "select id from assignments where pairing_id = ? and crew_member_id = ?",
            UUID.class,
            pairingId(code),
            crewId("AD-1003"));
    assertThat(item)
        .containsEntry("assignmentId", assignment.toString())
        .containsEntry("pairingId", pairingId(code).toString())
        .containsEntry("periodId", periodId().toString())
        .containsEntry("position", "CAPTAIN");
    assertThat((String) JsonPath.read(body, "$.crewMemberId"))
        .isEqualTo(crewId("AD-1003").toString());
    List<Map<String, Object>> duties = JsonPath.read(item, "$.duties");
    assertThat(duties).isNotEmpty();
    int legCount = 0;
    for (Map<String, Object> duty : duties) {
      Instant report = Instant.parse((String) duty.get("report"));
      Instant release = Instant.parse((String) duty.get("release"));
      List<Map<String, Object>> legs = JsonPath.read(duty, "$.legs");
      Instant firstDeparture = Instant.parse((String) legs.getFirst().get("departure"));
      Instant lastArrival = Instant.parse((String) legs.getLast().get("arrival"));
      // Cockpit report 60 min before the first departure, release 30 min after the last arrival.
      assertThat(Duration.between(report, firstDeparture)).isEqualTo(Duration.ofMinutes(60));
      assertThat(Duration.between(lastArrival, release)).isEqualTo(Duration.ofMinutes(30));
      assertThat(((Number) duty.get("fdpMinutes")).longValue())
          .isEqualTo(Duration.between(report, release).toMinutes());
      long block =
          legs.stream()
              .mapToLong(
                  l ->
                      Duration.between(
                              Instant.parse((String) l.get("departure")),
                              Instant.parse((String) l.get("arrival")))
                          .toMinutes())
              .sum();
      assertThat(((Number) duty.get("flightMinutes")).longValue()).isEqualTo(block);
      assertThat(legs.getFirst()).containsKeys("flightNo", "origin", "destination");
      legCount += legs.size();
    }
    assertThat(legCount)
        .isEqualTo(
            jdbc.queryForObject(
                "select count(*) from pairing_legs where pairing_id = ?",
                Integer.class,
                pairingId(code)));
  }

  @Test
  void absencesInTheRangeAreListed() throws Exception {
    UUID crew = crewId("AD-1003");
    jdbc.update(
        "insert into crew_absences (crew_member_id, type, start_date, end_date)"
            + " values (?, 'ANNUAL_LEAVE', '2027-01-30', '2027-02-02'),"
            + " (?, 'TRAINING', '2027-03-01', '2027-03-02')",
        crew,
        crew);

    mockMvc
        .perform(as(CREW, get("/api/v1/me/schedule" + JANUARY)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.absences.length()").value(1))
        .andExpect(jsonPath("$.absences[0].type").value("ANNUAL_LEAVE"))
        .andExpect(jsonPath("$.absences[0].startDate").value("2027-01-30"))
        .andExpect(jsonPath("$.absences[0].endDate").value("2027-02-02"));
  }

  /** Without from and to: the current month in the calendar zone (clock: 5 January 2027). */
  @Test
  void defaultsToTheCurrentMonth() throws Exception {
    mockMvc
        .perform(as(CREW, get("/api/v1/me/schedule")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.from").value("2027-01-01"))
        .andExpect(jsonPath("$.to").value("2027-01-31"));
    mockMvc
        .perform(as(CREW, get("/api/v1/me/schedule?from=2027-02-10")))
        .andExpect(jsonPath("$.to").value("2027-02-28"));
  }

  @Test
  void rangeIsChecked() throws Exception {
    mockMvc
        .perform(as(CREW, get("/api/v1/me/schedule?from=2027-01-01&to=2027-04-02")))
        .andExpect(status().isOk());
    mockMvc
        .perform(as(CREW, get("/api/v1/me/schedule?from=2027-01-01&to=2027-04-03")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.details[0].field").value("to"));
    mockMvc
        .perform(as(CREW, get("/api/v1/me/schedule?from=2027-01-10&to=2027-01-09")))
        .andExpect(status().isBadRequest());
    mockMvc
        .perform(as(CREW, get("/api/v1/me/schedule?from=10-01-2027")))
        .andExpect(status().isBadRequest());
  }

  /** PRD 14: /me is for crew; a crew member asking for another one's schedule gets 404. */
  @Test
  void accessFollowsTheMatrix() throws Exception {
    mockMvc.perform(as(ADMIN, get("/api/v1/me/schedule"))).andExpect(status().isForbidden());
    mockMvc.perform(as(SCHEDULER, get("/api/v1/me/limits"))).andExpect(status().isForbidden());
    mockMvc.perform(get("/api/v1/me/schedule")).andExpect(status().isUnauthorized());

    setPeriodStatus("PUBLISHED");
    String own = "/api/v1/crew-members/" + crewId("AD-1003") + "/schedule" + JANUARY;
    assertThat(schedule(CREW, own)).isEqualTo(schedule(CREW, "/api/v1/me/schedule" + JANUARY));
    for (String suffix : List.of("/schedule", "/limits")) {
      mockMvc
          .perform(as(CREW, get("/api/v1/crew-members/" + crewId("AD-1004") + suffix)))
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("NOT_FOUND"));
      mockMvc
          .perform(as(SCHEDULER, get("/api/v1/crew-members/" + UUID.randomUUID() + suffix)))
          .andExpect(status().isNotFound());
    }
  }
}
