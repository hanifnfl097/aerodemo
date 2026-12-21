package com.aerodemo.roster.api.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.RosterFixtures;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** PRD 13.3 {@code GET /roster-periods/{id}/violations} and the starting state of PRD 19. */
class PeriodViolationsIT extends RosterFixtures {

  @Override
  protected boolean keepSeededAssignments() {
    return true;
  }

  private String violations(String query) throws Exception {
    return body(
        mockMvc
            .perform(
                as(SCHEDULER, get("/api/v1/roster-periods/" + periodId() + "/violations" + query)))
            .andExpect(status().isOk())
            .andReturn());
  }

  @Test
  void seedHasNoErrorAndOnlyTheDocumentedWarnings() throws Exception {
    String body = violations("");

    assertThat((Integer) JsonPath.read(body, "$.errors")).isZero();
    List<Map<String, Object>> all = JsonPath.read(body, "$.violations");
    assertThat((Integer) JsonPath.read(body, "$.warnings")).isEqualTo(all.size()).isPositive();
    for (Map<String, Object> v : all) {
      String code = (String) v.get("code");
      if (code.equals("LIMIT_NEARLY_REACHED")) {
        assertThat(JsonPath.<String>read(v, "$.crew.employeeNo")).isEqualTo("AD-1003");
      } else {
        assertThat(code).isEqualTo("COMPLEMENT_INCOMPLETE");
        assertThat(v).doesNotContainKey("crew");
      }
    }
  }

  @Test
  void filtersCombineAndCountsFollowTheList() throws Exception {
    String warnings = violations("?severity=WARNING&code=COMPLEMENT_INCOMPLETE");
    List<String> codes = JsonPath.read(warnings, "$.violations[*].code");
    assertThat(codes).isNotEmpty().containsOnly("COMPLEMENT_INCOMPLETE");
    assertThat((Integer) JsonPath.read(warnings, "$.warnings")).isEqualTo(codes.size());

    String errors = violations("?severity=ERROR");
    assertThat((Integer) JsonPath.read(errors, "$.violations.length()")).isZero();

    String crew = violations("?crewMemberId=" + crewId("AD-1003"));
    assertThat(JsonPath.<List<String>>read(crew, "$.violations[*].code"))
        .containsOnly("LIMIT_NEARLY_REACHED");
    String nobody = violations("?code=FDP_EXCEEDED");
    assertThat((Integer) JsonPath.read(nobody, "$.violations.length()")).isZero();
  }

  /** An ERROR stored outside the API (here written straight to the table) is reported. */
  @Test
  void storedErrorIsReported() throws Exception {
    UUID pairing = pairingId("P2701-T8-7");
    jdbc.update(
        "insert into assignments (pairing_id, crew_member_id, position, slot_no, source,"
            + " span_start, span_end) select id, ?, 'PURSER', 1, 'MANUAL', span_start, span_end"
            + " from pairings where id = ?",
        crewId("AD-1015"),
        pairing);

    String body = violations("?severity=ERROR");

    assertThat((Integer) JsonPath.read(body, "$.errors")).isEqualTo(1);
    assertThat((String) JsonPath.read(body, "$.violations[0].code"))
        .isEqualTo("WEEKLY_REST_MISSING");
    assertThat((String) JsonPath.read(body, "$.violations[0].crew.employeeNo"))
        .isEqualTo("AD-1015");
  }

  @Test
  void accessAndErrors() throws Exception {
    String path = "/api/v1/roster-periods/" + periodId() + "/violations";
    mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
    mockMvc.perform(as(CREW, get(path))).andExpect(status().isForbidden());
    mockMvc.perform(as(ADMIN, get(path))).andExpect(status().isOk());
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/roster-periods/" + UUID.randomUUID() + "/violations")))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    mockMvc
        .perform(as(SCHEDULER, get(path + "?severity=FATAL")))
        .andExpect(status().isBadRequest());
  }
}
