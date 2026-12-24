package com.aerodemo.roster.api.swap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.RosterFixtures;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * PRD 13.9 end to end. The requester is AD-1003 (account ad-1003) and the target AD-1001, both
 * captains; assignments are made while the period is DRAFT, then it is published.
 */
class SwapIT extends RosterFixtures {

  private static final String PATH = "/api/v1/swap-requests";
  private static final String TARGET = "ad-1001";
  private static final String BYSTANDER = "ad-1007";

  private UUID assignmentOf(String pairing, String employeeNo) throws Exception {
    return UUID.fromString(read(assign(pairingId(pairing), employeeNo, "CAPTAIN", 1), "$.id"));
  }

  private static Map<String, Object> swapBody(UUID requested, UUID target, UUID counter) {
    Map<String, Object> body = new HashMap<>();
    body.put("requesterAssignmentId", requested);
    body.put("targetCrewMemberId", target);
    if (counter != null) {
      body.put("counterAssignmentId", counter);
    }
    return body;
  }

  private UUID requestSwap(UUID requested, UUID counter) throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                withJson(as(CREW, post(PATH)), swapBody(requested, crewId("AD-1001"), counter)))
            .andExpect(status().isCreated())
            .andReturn();
    return UUID.fromString(read(result, "$.id"));
  }

  private MockHttpServletRequestBuilder action(String user, UUID id, String action) {
    return as(user, post(PATH + "/" + id + "/" + action))
        .header(HttpHeaders.IF_MATCH, "\"" + versionOf("swap_requests", id) + "\"");
  }

  private String statusOf(UUID id) {
    return jdbc.queryForObject("select status from swap_requests where id = ?", String.class, id);
  }

  private Map<String, Object> assignmentRow(UUID id) {
    return jdbc.queryForMap("select crew_member_id, source from assignments where id = ?", id);
  }

  private List<String> typesOf(String user) {
    return notificationsOf(user).stream().map(n -> (String) n.get("type")).toList();
  }

  /** PRD 13.9 approve with SET CONSTRAINTS ... DEFERRED: two overlapping pairings change hands. */
  @Test
  void overlappingPairingsAreSwappedThroughTheWholeFlow() throws Exception {
    UUID requested = assignmentOf("P2701-T6-A", "AD-1003");
    UUID counter = assignmentOf("P2701-T6-B", "AD-1001");
    setPeriodStatus("PUBLISHED");
    Set<UUID> before = auditIds();

    MvcResult created =
        mockMvc
            .perform(
                withJson(
                    as(CREW, post(PATH)),
                    Map.of(
                        "requesterAssignmentId",
                        requested,
                        "targetCrewMemberId",
                        crewId("AD-1001"),
                        "counterAssignmentId",
                        counter,
                        "reason",
                        "Ada acara keluarga")))
            .andExpect(status().isCreated())
            .andExpect(header().string(HttpHeaders.ETAG, "\"0\""))
            .andExpect(jsonPath("$.status").value("PENDING_PEER"))
            .andExpect(jsonPath("$.requesterCrewMemberId").value(crewId("AD-1003").toString()))
            .andExpect(jsonPath("$.validationSnapshot.atRequest.errors").value(0))
            // v1.1.0: who and what, so that crew can read the request without other endpoints.
            .andExpect(jsonPath("$.requester.employeeNo").value("AD-1003"))
            .andExpect(jsonPath("$.target.crewMemberId").value(crewId("AD-1001").toString()))
            .andExpect(jsonPath("$.target.fullName").isNotEmpty())
            .andExpect(jsonPath("$.requesterAssignment.assignmentId").value(requested.toString()))
            .andExpect(jsonPath("$.requesterAssignment.pairingCode").value("P2701-T6-A"))
            .andExpect(jsonPath("$.requesterAssignment.position").value("CAPTAIN"))
            .andExpect(jsonPath("$.counterAssignment.pairingCode").value("P2701-T6-B"))
            .andReturn();
    UUID id = UUID.fromString(read(created, "$.id"));
    Instant firstDeparture =
        jdbc.queryForObject(
            "select span_start from assignments where id = ?", Instant.class, requested);
    // PRD 7.6: 48 hours before the first departure or 7 days after the request, the earlier.
    Instant expected = firstDeparture.minus(Duration.ofHours(48));
    Instant weekLater = clock.instant().plus(Duration.ofDays(7));
    assertThat(Instant.parse(read(created, "$.expiresAt")))
        .isEqualTo(expected.isBefore(weekLater) ? expected : weekLater);
    assertSingleAudit(before, "SWAP_REQUESTED", id);
    assertThat(typesOf(TARGET)).containsExactly("SWAP_REQUESTED");
    assertThat(typesOf(SCHEDULER)).isEmpty();

    mockMvc
        .perform(action(TARGET, id, "accept"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("PENDING_SCHEDULER"));
    assertThat(typesOf(SCHEDULER)).containsExactly("SWAP_REQUESTED");
    assertThat(typesOf("scheduler2")).containsExactly("SWAP_REQUESTED");

    before = auditIds();
    mockMvc
        .perform(action(SCHEDULER, id, "approve"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("APPROVED"))
        .andExpect(jsonPath("$.decidedBy").value(userId(SCHEDULER).toString()))
        .andExpect(jsonPath("$.validationSnapshot.atDecision.errors").value(0))
        .andExpect(jsonPath("$.validationSnapshot.atRequest").exists());

    assertThat(assignmentRow(requested))
        .containsEntry("crew_member_id", crewId("AD-1001"))
        .containsEntry("source", "SWAP");
    assertThat(assignmentRow(counter))
        .containsEntry("crew_member_id", crewId("AD-1003"))
        .containsEntry("source", "SWAP");
    assertSingleAudit(before, "SWAP_APPROVED", id);
    // SWAP_DECIDED to both, and no ASSIGNMENT_CHANGED on top (ADR 0002).
    assertThat(typesOf(CREW)).containsExactly("SWAP_DECIDED");
    assertThat(typesOf(TARGET)).containsExactlyInAnyOrder("SWAP_REQUESTED", "SWAP_DECIDED");
  }

  @Test
  void aOneWaySwapStaysVisibleToItsRequester() throws Exception {
    UUID requested = assignmentOf("P2701-T1-5", "AD-1003");
    setPeriodStatus("PUBLISHED");
    UUID id = requestSwap(requested, null);
    mockMvc.perform(action(TARGET, id, "accept")).andExpect(status().isOk());
    mockMvc.perform(action(SCHEDULER, id, "approve")).andExpect(status().isOk());

    assertThat(assignmentRow(requested)).containsEntry("crew_member_id", crewId("AD-1001"));
    mockMvc
        .perform(as(CREW, get(PATH)))
        .andExpect(jsonPath("$.content.length()").value(1))
        .andExpect(jsonPath("$.content[0].status").value("APPROVED"))
        .andExpect(jsonPath("$.content[0].requester.employeeNo").value("AD-1003"))
        .andExpect(jsonPath("$.content[0].target.employeeNo").value("AD-1001"))
        .andExpect(jsonPath("$.content[0].requesterAssignment.pairingCode").value("P2701-T1-5"))
        .andExpect(jsonPath("$.content[0].counterAssignment").isEmpty());
    mockMvc
        .perform(as(TARGET, get(PATH + "/" + id)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.requester.employeeNo").value("AD-1003"));
  }

  @Test
  void aSwapThatBreaksARuleIsIllegal() throws Exception {
    UUID requested = assignmentOf("P2701-T6-A", "AD-1003");
    assignmentOf("P2701-T6-B", "AD-1001");
    setPeriodStatus("PUBLISHED");

    // AD-1001 would fly both overlapping T6 pairings.
    mockMvc
        .perform(withJson(as(CREW, post(PATH)), swapBody(requested, crewId("AD-1001"), null)))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("SWAP_ILLEGAL"))
        .andExpect(jsonPath("$.violations[0].code").value("ASSIGNMENT_OVERLAP"));
    assertThat(jdbc.queryForObject("select count(*) from swap_requests", Integer.class)).isZero();
  }

  @Test
  void creationRulesAreEnforced() throws Exception {
    UUID requested = assignmentOf("P2701-T1-5", "AD-1003");
    UUID targets = assignmentOf("P2701-T6-B", "AD-1001");
    UUID bystanders =
        UUID.fromString(
            read(assign(pairingId("P2701-T1-4"), "AD-1007", "FIRST_OFFICER", 1), "$.id"));
    setPeriodStatus("PUBLISHED");

    for (Map<String, Object> body :
        List.<Map<String, Object>>of(
            swapBody(targets, crewId("AD-1001"), null),
            swapBody(requested, crewId("AD-1003"), null),
            swapBody(requested, crewId("AD-1007"), null),
            swapBody(requested, crewId("AD-1001"), bystanders),
            swapBody(UUID.randomUUID(), crewId("AD-1001"), null),
            Map.<String, Object>of("requesterAssignmentId", requested))) {
      mockMvc
          .perform(withJson(as(CREW, post(PATH)), body))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }
    mockMvc
        .perform(withJson(as(SCHEDULER, post(PATH)), swapBody(requested, crewId("AD-1001"), null)))
        .andExpect(status().isForbidden());
    assertThat(jdbc.queryForObject("select count(*) from swap_requests", Integer.class)).isZero();
  }

  @Test
  void aDraftPeriodCannotBeSwapped() throws Exception {
    UUID requested = assignmentOf("P2701-T1-5", "AD-1003");

    mockMvc
        .perform(withJson(as(CREW, post(PATH)), swapBody(requested, crewId("AD-1001"), null)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PERIOD_NOT_EDITABLE"));
  }

  @Test
  void theFirstDepartureNeedsFortyEightHoursNotice() throws Exception {
    UUID requested = assignmentOf("P2701-T1-5", "AD-1003");
    setPeriodStatus("PUBLISHED");
    Instant departure =
        jdbc.queryForObject(
            "select span_start from assignments where id = ?", Instant.class, requested);
    clock.set(departure.minus(Duration.ofHours(47)));
    forgetTokens();

    mockMvc
        .perform(withJson(as(CREW, post(PATH)), swapBody(requested, crewId("AD-1001"), null)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.details[0].field").value("requesterAssignmentId"));
  }

  @Test
  void anAssignmentHasOneOpenRequestAndKeysReplay() throws Exception {
    UUID requested = assignmentOf("P2701-T1-5", "AD-1003");
    setPeriodStatus("PUBLISHED");
    String key = UUID.randomUUID().toString();
    Map<String, Object> body = swapBody(requested, crewId("AD-1001"), null);

    MvcResult first =
        mockMvc
            .perform(withJson(as(CREW, post(PATH)), body).header("Idempotency-Key", key))
            .andExpect(status().isCreated())
            .andReturn();
    mockMvc
        .perform(withJson(as(CREW, post(PATH)), body).header("Idempotency-Key", key))
        .andExpect(status().isCreated())
        .andExpect(header().string("Idempotent-Replayed", "true"))
        .andExpect(jsonPath("$.id").value((String) read(first, "$.id")));
    mockMvc
        .perform(withJson(as(CREW, post(PATH)), body))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));
  }

  @Test
  void approvalRevalidatesOnCurrentData() throws Exception {
    UUID requested = assignmentOf("P2701-T6-A", "AD-1003");
    setPeriodStatus("PUBLISHED");
    UUID id = requestSwap(requested, null);
    mockMvc.perform(action(TARGET, id, "accept")).andExpect(status().isOk());
    // Meanwhile AD-1001 gets the overlapping T6-B.
    Map<String, Object> late =
        assignmentBody(pairingId("P2701-T6-B"), crewId("AD-1001"), "CAPTAIN", 1);
    late.put("changeReason", "Kru sakit diganti");
    mockMvc
        .perform(withJson(as(SCHEDULER, post("/api/v1/assignments")), late))
        .andExpect(status().isCreated());
    Set<UUID> before = auditIds();

    mockMvc
        .perform(action(SCHEDULER, id, "approve"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("SWAP_ILLEGAL"));

    assertThat(statusOf(id)).isEqualTo("PENDING_SCHEDULER");
    assertThat(assignmentRow(requested)).containsEntry("crew_member_id", crewId("AD-1003"));
    assertNoNewAudit(before);
  }

  @Test
  void eachPartyActsOnlyForItself() throws Exception {
    UUID requested = assignmentOf("P2701-T1-5", "AD-1003");
    setPeriodStatus("PUBLISHED");
    UUID id = requestSwap(requested, null);

    mockMvc.perform(action(CREW, id, "accept")).andExpect(status().isForbidden());
    mockMvc.perform(action(TARGET, id, "cancel")).andExpect(status().isForbidden());
    mockMvc.perform(action(BYSTANDER, id, "accept")).andExpect(status().isNotFound());
    mockMvc.perform(as(BYSTANDER, get(PATH + "/" + id))).andExpect(status().isNotFound());
    mockMvc.perform(as(BYSTANDER, get(PATH))).andExpect(jsonPath("$.content.length()").value(0));
    mockMvc.perform(as(TARGET, get(PATH + "/" + id))).andExpect(status().isOk());
    mockMvc
        .perform(as(SCHEDULER, get(PATH + "?status=PENDING_PEER")))
        .andExpect(jsonPath("$.content.length()").value(1));
    // A scheduler decides only after the target agreed.
    mockMvc
        .perform(withJson(action(SCHEDULER, id, "reject"), Map.of("note", "Tidak bisa")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("STATE_TRANSITION_INVALID"));
    mockMvc
        .perform(as(TARGET, post(PATH + "/" + id + "/accept")))
        .andExpect(status().isPreconditionRequired());
  }

  @Test
  void theTargetDeclines() throws Exception {
    UUID requested = assignmentOf("P2701-T1-5", "AD-1003");
    setPeriodStatus("PUBLISHED");
    UUID id = requestSwap(requested, null);
    Set<UUID> before = auditIds();

    mockMvc
        .perform(action(TARGET, id, "decline"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("REJECTED"));

    assertSingleAudit(before, "SWAP_DECLINED", id);
    assertThat((String) notificationsOf(CREW).getFirst().get("body"))
        .contains("ditolak kru target");
    mockMvc
        .perform(action(TARGET, id, "accept"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("STATE_TRANSITION_INVALID"));
  }

  @Test
  void theSchedulerRejectsWithANote() throws Exception {
    UUID requested = assignmentOf("P2701-T1-5", "AD-1003");
    setPeriodStatus("PUBLISHED");
    UUID id = requestSwap(requested, null);
    mockMvc.perform(action(TARGET, id, "accept")).andExpect(status().isOk());

    mockMvc
        .perform(withJson(action(SCHEDULER, id, "reject"), Map.of("note", "")))
        .andExpect(status().isBadRequest());
    mockMvc
        .perform(withJson(action(SCHEDULER, id, "reject"), Map.of("note", "Tidak bisa")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("REJECTED"))
        .andExpect(jsonPath("$.decisionNote").value("Tidak bisa"));
    assertThat(assignmentRow(requested)).containsEntry("crew_member_id", crewId("AD-1003"));
  }

  @Test
  void anOpenSwapBlocksDeletingItsAssignmentUntilCancelled() throws Exception {
    UUID requested = assignmentOf("P2701-T1-5", "AD-1003");
    setPeriodStatus("PUBLISHED");
    UUID id = requestSwap(requested, null);
    String deletePath = "/api/v1/assignments/" + requested + "?changeReason=Pairing dibatalkan";

    mockMvc
        .perform(as(SCHEDULER, delete(deletePath)).header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("STATE_TRANSITION_INVALID"));

    mockMvc
        .perform(action(CREW, id, "cancel"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("CANCELLED"));
    assertThat(typesOf(TARGET)).containsExactlyInAnyOrder("SWAP_REQUESTED", "SWAP_DECIDED");
    mockMvc
        .perform(as(SCHEDULER, delete(deletePath)).header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isNoContent());
    assertThat(jdbc.queryForObject("select count(*) from swap_requests", Integer.class)).isZero();
  }
}
