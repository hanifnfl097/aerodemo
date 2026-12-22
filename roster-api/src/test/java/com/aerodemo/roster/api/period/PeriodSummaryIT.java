package com.aerodemo.roster.api.period;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.RosterFixtures;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** PRD 13.4 {@code GET /roster-periods/{id}/summary} on the seeded period. */
class PeriodSummaryIT extends RosterFixtures {

  @Override
  protected boolean keepSeededAssignments() {
    return true;
  }

  private String summary(String user) throws Exception {
    return body(
        mockMvc
            .perform(as(user, get("/api/v1/roster-periods/" + periodId() + "/summary")))
            .andExpect(status().isOk())
            .andReturn());
  }

  @Test
  void countsMatchTheDataAndTheViolations() throws Exception {
    String body = summary(SCHEDULER);
    String violations =
        body(
            mockMvc
                .perform(as(SCHEDULER, get("/api/v1/roster-periods/" + periodId() + "/violations")))
                .andReturn());

    assertThat((String) JsonPath.read(body, "$.status")).isEqualTo("DRAFT");
    assertThat((Integer) JsonPath.read(body, "$.pairings"))
        .isEqualTo(
            jdbc.queryForObject(
                "select count(*) from pairings where roster_period_id = ? and status = 'ACTIVE'",
                Integer.class,
                periodId()));
    assertThat((Integer) JsonPath.read(body, "$.slots.filled"))
        .isEqualTo(jdbc.queryForObject("select count(*) from assignments", Integer.class));
    assertThat((Integer) JsonPath.read(body, "$.slots.required"))
        .isGreaterThan(JsonPath.<Integer>read(body, "$.slots.filled"));
    assertThat((Integer) JsonPath.read(body, "$.errors"))
        .isEqualTo(JsonPath.<Integer>read(violations, "$.errors"));
    assertThat((Integer) JsonPath.read(body, "$.warnings"))
        .isEqualTo(JsonPath.<Integer>read(violations, "$.warnings"));
  }

  @Test
  void crewHoursAreSummedPerCrewMember() throws Exception {
    String body = summary(ADMIN);
    List<Map<String, Object>> crew = JsonPath.read(body, "$.crew");
    assertThat(crew)
        .hasSize(
            jdbc.queryForObject(
                "select count(distinct crew_member_id) from assignments", Integer.class));
    List<String> employeeNos = crew.stream().map(c -> (String) c.get("employeeNo")).toList();
    assertThat(employeeNos).isSorted();

    UUID id = crewId("AD-1003");
    Map<String, Object> captain =
        crew.stream()
            .filter(c -> c.get("crewMemberId").equals(id.toString()))
            .findFirst()
            .orElseThrow();
    assertThat(((Number) captain.get("assignments")).intValue())
        .isEqualTo(
            jdbc.queryForObject(
                "select count(*) from assignments where crew_member_id = ?", Integer.class, id));
    assertThat(((Number) captain.get("flightMinutes")).longValue())
        .isEqualTo(
            jdbc.queryForObject(
                    """
                    select sum(extract(epoch from f.sched_arrival - f.sched_departure) / 60)
                    from assignments a join pairing_legs pl on pl.pairing_id = a.pairing_id
                    join flights f on f.id = pl.flight_id where a.crew_member_id = ?
                    """,
                    Number.class,
                    id)
                .longValue())
        .isPositive();
  }

  @Test
  void onlyStaffMayReadIt() throws Exception {
    mockMvc
        .perform(as(CREW, get("/api/v1/roster-periods/" + periodId() + "/summary")))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/roster-periods/" + UUID.randomUUID() + "/summary")))
        .andExpect(status().isNotFound());
  }
}
