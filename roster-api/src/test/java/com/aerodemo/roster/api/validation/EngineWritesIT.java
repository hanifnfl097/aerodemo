package com.aerodemo.roster.api.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.RosterFixtures;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

/**
 * PRD 13.4 and 13.5 with the rule engine behind every write: rejections carry every violation,
 * warnings ride along on success, and a leg or flight change that breaks a rule for assigned crew
 * is refused with PAIRING_INVALID. Starts from an empty roster.
 */
class EngineWritesIT extends RosterFixtures {

  @Test
  void createRejectedByTheEngineStoresNothing() throws Exception {
    Set<UUID> before = auditIds();
    mockMvc
        .perform(
            withJson(
                as(SCHEDULER, post("/api/v1/assignments")),
                assignmentBody(pairingId("P2701-T4-1"), crewId("AD-1009"), "FIRST_OFFICER", 1)))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("ASSIGNMENT_REJECTED"))
        .andExpect(jsonPath("$.violations[0].code").value("ABSENCE_CONFLICT"))
        .andExpect(jsonPath("$.violations[0].ruleId").value("R11"))
        .andExpect(jsonPath("$.violations[0].crew.employeeNo").value("AD-1009"))
        .andExpect(jsonPath("$.violations[0].crew.fullName").isNotEmpty())
        .andExpect(jsonPath("$.violations[0].message").value(Matchers.containsString("cuti")));
    assertThat(jdbc.queryForObject("select count(*) from assignments", Integer.class)).isZero();
    assertNoNewAudit(before);
  }

  @Test
  void createWithAWarningSucceedsAndReturnsIt() throws Exception {
    mockMvc
        .perform(
            withJson(
                as(SCHEDULER, post("/api/v1/assignments")),
                assignmentBody(pairingId("P2701-T3-A"), crewId("AD-1007"), "FIRST_OFFICER", 1)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.warnings.length()").value(1))
        .andExpect(jsonPath("$.warnings[0].code").value("CREDENTIAL_EXPIRING_SOON"))
        .andExpect(jsonPath("$.warnings[0].actual").value(8))
        .andExpect(jsonPath("$.warnings[0].unit").value("DAYS"));
  }

  @Test
  void updateToACrewMemberWhoBreaksARuleIsRejected() throws Exception {
    UUID id =
        UUID.fromString(
            read(assign(pairingId("P2701-T4-1"), "AD-1008", "FIRST_OFFICER", 1), "$.id"));

    mockMvc
        .perform(
            withJson(
                    as(SCHEDULER, put("/api/v1/assignments/" + id)),
                    Map.of("crewMemberId", crewId("AD-1009")))
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.violations[0].code").value("ABSENCE_CONFLICT"));
    assertThat(
            jdbc.queryForObject(
                "select crew_member_id from assignments where id = ?", UUID.class, id))
        .isEqualTo(crewId("AD-1008"));
  }

  /** A captain on a cabin seat breaks R13 before any database constraint is reached. */
  @Test
  void positionMismatchIsAnEngineError() throws Exception {
    mockMvc
        .perform(
            withJson(
                as(SCHEDULER, post("/api/v1/assignments/validate")),
                assignmentBody(pairingId("P2701-T1-1"), crewId("AD-1002"), "PURSER", 1)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.allowed").value(false))
        .andExpect(jsonPath("$.violations[*].code").value(Matchers.hasItem("POSITION_MISMATCH")));
  }

  /** Rest between two pairings shorter than 9 hours for cockpit crew is REST_TOO_SHORT. */
  @Test
  void shortRestBetweenPairingsIsRejected() throws Exception {
    // 20 Jan: 08:00-11:45 WIB, release 12:15. Second pairing reports 20:00, rest 7h45.
    UUID first = createPairing("ZP-1", roundTripLegs("A", 20));
    UUID out = createFlight("ZXB1", "CGK", "SUB", "2027-01-20T14:00:00Z", "2027-01-20T15:30:00Z");
    UUID back = createFlight("ZXB2", "SUB", "CGK", "2027-01-20T16:15:00Z", "2027-01-20T17:45:00Z");
    UUID second = createPairing("ZP-2", List.of(leg(out, 1, 1), leg(back, 1, 2)));
    assign(first, "AD-1002", "CAPTAIN", 1);

    mockMvc
        .perform(
            withJson(
                as(SCHEDULER, post("/api/v1/assignments")),
                assignmentBody(second, crewId("AD-1002"), "CAPTAIN", 1)))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.violations[*].code").value(Matchers.hasItem("REST_TOO_SHORT")));
  }

  /** PRD 13.4 PUT /pairings/{id}/legs: new legs that stretch the duty past 14 hours. */
  @Test
  void legChangeThatBreaksFdpIsRefused() throws Exception {
    UUID pairing = createPairing("ZP-1", roundTripLegs("A", 20));
    assign(pairing, "AD-1002", "CAPTAIN", 1);
    // Out 08:00 WIB, back at 21:30 WIB: report 07:00, release 22:00, FDP 15 hours.
    UUID out = createFlight("ZXC1", "CGK", "SUB", "2027-01-20T01:00:00Z", "2027-01-20T02:30:00Z");
    UUID back = createFlight("ZXC2", "SUB", "CGK", "2027-01-20T13:00:00Z", "2027-01-20T14:30:00Z");
    Set<UUID> before = auditIds();

    mockMvc
        .perform(
            withJson(
                    as(SCHEDULER, put("/api/v1/pairings/" + pairing + "/legs")),
                    Map.of("legs", List.of(leg(out, 1, 1), leg(back, 1, 2))))
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("PAIRING_INVALID"))
        .andExpect(jsonPath("$.violations[0].code").value("FDP_EXCEEDED"))
        .andExpect(jsonPath("$.violations[0].crew.employeeNo").value("AD-1002"));
    assertThat(versionOf("pairings", pairing)).isZero();
    assertNoNewAudit(before);
  }

  /** PRD 13.4 PUT /flights/{id}: moving the return flight late does the same. */
  @Test
  void flightChangeThatBreaksFdpIsRefused() throws Exception {
    List<Map<String, Object>> legs = roundTripLegs("A", 20);
    UUID pairing = createPairing("ZP-1", legs);
    assign(pairing, "AD-1002", "CAPTAIN", 1);
    UUID back = (UUID) legs.get(1).get("flightId");
    Map<String, Object> late =
        flightBody("ZXA2", "SUB", "CGK", "2027-01-20T13:00:00Z", "2027-01-20T14:30:00Z");
    late.remove("periodId");

    mockMvc
        .perform(
            withJson(as(SCHEDULER, put("/api/v1/flights/" + back)), late)
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("PAIRING_INVALID"))
        .andExpect(jsonPath("$.violations[0].code").value("FDP_EXCEEDED"));
    assertThat(versionOf("flights", back)).isZero();
  }

  /**
   * Decision of 2026-12-21 (ADR 0002): eligible first; cockpit by the smallest remaining flight
   * time over 7 days, month and year, most first; then employee number.
   */
  @Test
  void candidatesAreOrderedByEligibilityThenRemainingHours() throws Exception {
    assign(pairingId("P2701-T1-1"), "AD-1002", "CAPTAIN", 1);
    assign(pairingId("P2701-T1-2"), "AD-1002", "CAPTAIN", 1);
    UUID target = pairingId("P2701-T1-3");

    String captains =
        body(
            mockMvc
                .perform(
                    as(
                        SCHEDULER,
                        get("/api/v1/pairings/" + target + "/candidates?position=CAPTAIN")))
                .andExpect(status().isOk())
                .andReturn());
    List<String> order = JsonPath.read(captains, "$[*].employeeNo");
    List<Boolean> eligible = JsonPath.read(captains, "$[*].eligible");
    assertThat(eligible).doesNotContain(false);
    // AD-1002 flew 11 hours already, so it has the least left and comes last.
    assertThat(order).endsWith("AD-1002");
    assertThat(order.subList(0, order.size() - 1)).isSorted();

    String attendants =
        body(
            mockMvc
                .perform(
                    as(
                        SCHEDULER,
                        get(
                            "/api/v1/pairings/"
                                + target
                                + "/candidates?position=FLIGHT_ATTENDANT")))
                .andReturn());
    List<String> cabin = JsonPath.read(attendants, "$[?(@.eligible == true)].employeeNo");
    assertThat(cabin).isNotEmpty().isSorted();
  }

  /** An ineligible candidate goes last and shows its first ERROR. */
  @Test
  void ineligibleCandidateShowsItsTopViolation() throws Exception {
    String body =
        body(
            mockMvc
                .perform(
                    as(
                        SCHEDULER,
                        get(
                            "/api/v1/pairings/"
                                + pairingId("P2701-T4-1")
                                + "/candidates?position=FIRST_OFFICER")))
                .andReturn());

    List<Map<String, Object>> all = JsonPath.read(body, "$");
    Map<String, Object> last = all.getLast();
    assertThat(last).containsEntry("employeeNo", "AD-1009").containsEntry("eligible", false);
    assertThat(JsonPath.<String>read(last, "$.topViolation.code")).isEqualTo("ABSENCE_CONFLICT");
    assertThat((Integer) last.get("errorCount")).isEqualTo(1);
    assertThat(all.subList(0, all.size() - 1))
        .allMatch(c -> Boolean.TRUE.equals(c.get("eligible")));
  }
}
