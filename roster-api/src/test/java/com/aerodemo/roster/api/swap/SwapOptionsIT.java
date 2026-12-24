package com.aerodemo.roster.api.swap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.RosterFixtures;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * GET /me/swap-options (v1.1.0, ADR 0002): what AD-1003 (account ad-1003) may choose from when
 * asking to swap one of their captain assignments.
 */
class SwapOptionsIT extends RosterFixtures {

  private static final String PATH = "/api/v1/me/swap-options?assignmentId=";

  private UUID assignmentOf(String pairing, String employeeNo, String position) throws Exception {
    return UUID.fromString(read(assign(pairingId(pairing), employeeNo, position, 1), "$.id"));
  }

  @Test
  void ownPublishedAssignmentListsActiveColleaguesOfTheSamePosition() throws Exception {
    UUID own = assignmentOf("P2701-T1-5", "AD-1003", "CAPTAIN");
    UUID counter = assignmentOf("P2701-T6-B", "AD-1001", "CAPTAIN");
    assignmentOf("P2701-T1-4", "AD-1007", "FIRST_OFFICER");
    setPeriodStatus("PUBLISHED");

    String body =
        mockMvc
            .perform(as(CREW, get(PATH + own)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.assignmentId").value(own.toString()))
            .andExpect(jsonPath("$.position").value("CAPTAIN"))
            .andExpect(jsonPath("$.minNoticeOk").value(true))
            .andReturn()
            .getResponse()
            .getContentAsString();

    List<String> numbers = JsonPath.read(body, "$.candidates[*].employeeNo");
    assertThat(numbers).contains("AD-1001").doesNotContain("AD-1003", "AD-1007");
    for (String number : numbers) {
      assertThat(
              jdbc.queryForObject(
                  "select position from crew_members where employee_no = ?", String.class, number))
          .isEqualTo("CAPTAIN");
    }

    List<String> counters =
        JsonPath.read(
            body, "$.candidates[?(@.employeeNo == 'AD-1001')].assignments[*].assignmentId");
    assertThat(counters).containsExactly(counter.toString());
    List<String> codes =
        JsonPath.read(
            body, "$.candidates[?(@.employeeNo == 'AD-1001')].assignments[*].pairingCode");
    assertThat(codes).containsExactly("P2701-T6-B");
  }

  @Test
  void onlyOwnAssignmentsAndOnlyCrew() throws Exception {
    assignmentOf("P2701-T1-5", "AD-1003", "CAPTAIN");
    UUID others = assignmentOf("P2701-T6-B", "AD-1001", "CAPTAIN");
    setPeriodStatus("PUBLISHED");

    mockMvc.perform(as(CREW, get(PATH + others))).andExpect(status().isNotFound());
    mockMvc.perform(as(CREW, get(PATH + UUID.randomUUID()))).andExpect(status().isNotFound());
    mockMvc.perform(as(SCHEDULER, get(PATH + others))).andExpect(status().isForbidden());
  }

  @Test
  void aDraftPeriodOffersNothing() throws Exception {
    UUID own = assignmentOf("P2701-T1-5", "AD-1003", "CAPTAIN");

    mockMvc
        .perform(as(CREW, get(PATH + own)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PERIOD_NOT_EDITABLE"));
  }

  @Test
  void tooLateForNoticeIsFlaggedAndEarlyCountersAreLeftOut() throws Exception {
    UUID own = assignmentOf("P2701-T1-5", "AD-1003", "CAPTAIN");
    assignmentOf("P2701-T6-B", "AD-1001", "CAPTAIN");
    setPeriodStatus("PUBLISHED");
    Instant departure =
        jdbc.queryForObject("select span_start from assignments where id = ?", Instant.class, own);
    // Everything in the period departs before now + 48 hours: no counter can be offered.
    clock.set(departure.plus(Duration.ofDays(60)).minus(Duration.ofHours(47)));
    forgetTokens();

    String body =
        mockMvc
            .perform(as(CREW, get(PATH + own)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.minNoticeOk").value(false))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(JsonPath.<List<Object>>read(body, "$.candidates[*].assignments[*]")).isEmpty();
  }
}
