package com.aerodemo.roster.api.period;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.RosterFixtures;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;

/** PRD 10 with {@code publish.require-full-complement: false}: only ERROR blocks publishing. */
@TestPropertySource(properties = "roster.rules.publish.require-full-complement=false")
class PublishWithoutFullComplementIT extends RosterFixtures {

  @Override
  protected boolean keepSeededAssignments() {
    return true;
  }

  private String publishPath() {
    return "/api/v1/roster-periods/" + periodId() + "/publish";
  }

  private String ifMatch() {
    return "\"" + versionOf("roster_periods", periodId()) + "\"";
  }

  @Test
  void unfilledSeatsDoNotBlock() throws Exception {
    mockMvc
        .perform(as(SCHEDULER, post(publishPath())).header(HttpHeaders.IF_MATCH, ifMatch()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("PUBLISHED"));
  }

  @Test
  void anErrorStillBlocksAndOnlyErrorsAreListed() throws Exception {
    UUID pairing = pairingId("P2701-T8-7");
    jdbc.update(
        "insert into assignments (pairing_id, crew_member_id, position, slot_no, source,"
            + " span_start, span_end) select id, ?, 'PURSER', 1, 'MANUAL', span_start, span_end"
            + " from pairings where id = ?",
        crewId("AD-1015"),
        pairing);

    String body =
        body(
            mockMvc
                .perform(as(SCHEDULER, post(publishPath())).header(HttpHeaders.IF_MATCH, ifMatch()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("PERIOD_HAS_ERRORS"))
                .andReturn());

    List<String> codes = JsonPath.read(body, "$.violations[*].code");
    assertThat(codes).containsExactly("WEEKLY_REST_MISSING");
  }
}
