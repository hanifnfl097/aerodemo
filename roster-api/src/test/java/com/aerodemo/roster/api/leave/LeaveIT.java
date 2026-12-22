package com.aerodemo.roster.api.leave;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.RosterFixtures;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** PRD 13.8 end to end: create, conflicts, decisions, cancellation, access and side effects. */
class LeaveIT extends RosterFixtures {

  private static final String PATH = "/api/v1/leave-requests";
  private static final String OTHER_CREW = "ad-1007";

  private static Map<String, Object> leave(String type, String start, String end) {
    Map<String, Object> body = new HashMap<>();
    body.put("type", type);
    body.put("startDate", start);
    body.put("endDate", end);
    return body;
  }

  private MvcResult create(Map<String, Object> body) throws Exception {
    return mockMvc
        .perform(withJson(as(CREW, post(PATH)), body))
        .andExpect(status().isCreated())
        .andReturn();
  }

  private UUID createId(String start, String end) throws Exception {
    return UUID.fromString(read(create(leave("ANNUAL_LEAVE", start, end)), "$.id"));
  }

  private MockHttpServletRequestBuilder decide(UUID id, String action, long version) {
    return as(SCHEDULER, post(PATH + "/" + id + "/" + action))
        .header(HttpHeaders.IF_MATCH, "\"" + version + "\"");
  }

  private String statusOf(UUID id) {
    return jdbc.queryForObject("select status from leave_requests where id = ?", String.class, id);
  }

  @Test
  void crewMemberRequestsLeaveWithoutConflicts() throws Exception {
    Set<UUID> before = auditIds();
    Map<String, Object> body = leave("ANNUAL_LEAVE", "2027-02-10", "2027-02-12");
    body.put("reason", "Acara keluarga");

    MvcResult result =
        mockMvc
            .perform(withJson(as(CREW, post(PATH)), body))
            .andExpect(status().isCreated())
            .andExpect(header().string(HttpHeaders.ETAG, "\"0\""))
            .andExpect(jsonPath("$.status").value("PENDING"))
            .andExpect(jsonPath("$.crewMemberId").value(crewId("AD-1003").toString()))
            .andExpect(jsonPath("$.type").value("ANNUAL_LEAVE"))
            .andExpect(jsonPath("$.reason").value("Acara keluarga"))
            .andExpect(jsonPath("$.conflicts.length()").value(0))
            .andReturn();

    UUID id = UUID.fromString(read(result, "$.id"));
    assertThat(result.getResponse().getHeader(HttpHeaders.LOCATION)).isEqualTo(PATH + "/" + id);
    assertSingleAudit(before, "LEAVE_REQUESTED", id);
    // PRD 18.2: a new request notifies no one.
    assertThat(notificationsOf(SCHEDULER)).isEmpty();
  }

  @Test
  void conflictsListTheAssignmentsInsideTheDates() throws Exception {
    assign(pairingId("P2701-T1-3"), "AD-1003", "CAPTAIN", 1);

    mockMvc
        .perform(withJson(as(CREW, post(PATH)), leave("TRAINING", "2027-01-06", "2027-01-06")))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.conflicts.length()").value(1))
        .andExpect(jsonPath("$.conflicts[0].pairingCode").value("P2701-T1-3"))
        .andExpect(jsonPath("$.conflicts[0].position").value("CAPTAIN"));
  }

  @Test
  void invalidRequestsAreRejected() throws Exception {
    createId("2027-02-10", "2027-02-12");
    jdbc.update(
        "insert into crew_absences (crew_member_id, type, start_date, end_date)"
            + " values (?, 'TRAINING', date '2027-03-01', date '2027-03-02')",
        crewId("AD-1003"));

    for (Map<String, Object> body :
        List.<Map<String, Object>>of(
            leave("SICK", "2027-02-20", "2027-02-21"),
            leave("ANNUAL_LEAVE", "2027-02-21", "2027-02-20"),
            // The clock stands at 5 January 2027 WIB.
            leave("ANNUAL_LEAVE", "2027-01-04", "2027-01-06"),
            leave("ANNUAL_LEAVE", "2027-03-02", "2027-03-03"),
            leave("ANNUAL_LEAVE", "2027-02-12", "2027-02-14"),
            Map.<String, Object>of("type", "ANNUAL_LEAVE", "startDate", "2027-02-20"))) {
      mockMvc
          .perform(withJson(as(CREW, post(PATH)), body))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }
    assertThat(jdbc.queryForObject("select count(*) from leave_requests", Integer.class))
        .isEqualTo(1);
  }

  @Test
  void onlyCrewRequestLeave() throws Exception {
    mockMvc
        .perform(
            withJson(as(SCHEDULER, post(PATH)), leave("ANNUAL_LEAVE", "2027-02-10", "2027-02-12")))
        .andExpect(status().isForbidden());
  }

  @Test
  void approvalCreatesTheAbsenceNotifiesAndAudits() throws Exception {
    UUID id = createId("2027-02-10", "2027-02-12");
    Set<UUID> before = auditIds();

    mockMvc
        .perform(withJson(decide(id, "approve", 0), Map.of("note", "Selamat berlibur")))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.ETAG, "\"1\""))
        .andExpect(jsonPath("$.status").value("APPROVED"))
        .andExpect(jsonPath("$.decidedBy").value(userId(SCHEDULER).toString()))
        .andExpect(jsonPath("$.decisionNote").value("Selamat berlibur"));

    Map<String, Object> absence =
        jdbc.queryForMap(
            "select id, type, start_date::text as start, end_date::text as end"
                + " from crew_absences where leave_request_id = ?",
            id);
    assertThat(absence)
        .containsEntry("type", "ANNUAL_LEAVE")
        .containsEntry("start", "2027-02-10")
        .containsEntry("end", "2027-02-12");
    Map<String, Object> audit = assertSingleAudit(before, "LEAVE_APPROVED", id);
    assertThat((String) audit.get("after_json")).contains("absenceId");
    List<Map<String, Object>> notifications = notificationsOf(CREW);
    assertThat(notifications).hasSize(1);
    assertThat(notifications.getFirst()).containsEntry("type", "LEAVE_DECIDED");
    assertThat((String) notifications.getFirst().get("body"))
        .contains("cuti tahunan")
        .contains("2027-02-10")
        .contains("disetujui");

    // The absence follows its request: it is not deleted by hand.
    UUID absenceId = (UUID) absence.get("id");
    mockMvc
        .perform(
            as(
                    SCHEDULER,
                    delete("/api/v1/crew-members/" + crewId("AD-1003") + "/absences/" + absenceId))
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("STATE_TRANSITION_INVALID"));
  }

  @Test
  void approvalIsRefusedWhileAssignmentsRemain() throws Exception {
    UUID id = createId("2027-01-06", "2027-01-06");
    // Assigned after the request was made.
    assign(pairingId("P2701-T1-3"), "AD-1003", "CAPTAIN", 1);
    Set<UUID> before = auditIds();

    mockMvc
        .perform(decide(id, "approve", 0))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("LEAVE_CONFLICTS_WITH_ASSIGNMENTS"))
        .andExpect(jsonPath("$.violations[0].code").value("ABSENCE_CONFLICT"));

    assertThat(statusOf(id)).isEqualTo("PENDING");
    assertNoNewAudit(before);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from crew_absences where leave_request_id = ?", Integer.class, id))
        .isZero();
  }

  @Test
  void decisionsNeedIfMatchAndTheCurrentVersion() throws Exception {
    UUID id = createId("2027-02-10", "2027-02-12");

    mockMvc
        .perform(as(SCHEDULER, post(PATH + "/" + id + "/approve")))
        .andExpect(status().isPreconditionRequired());
    mockMvc
        .perform(decide(id, "approve", 7))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
    assertThat(statusOf(id)).isEqualTo("PENDING");
  }

  @Test
  void rejectionNeedsANoteAndNotifiesWithIt() throws Exception {
    UUID id = createId("2027-02-10", "2027-02-12");
    Set<UUID> before = auditIds();

    mockMvc
        .perform(withJson(decide(id, "reject", 0), Map.of("note", " ")))
        .andExpect(status().isBadRequest());
    mockMvc
        .perform(withJson(decide(id, "reject", 0), Map.of("note", "Kru pengganti tidak ada")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("REJECTED"));

    assertSingleAudit(before, "LEAVE_REJECTED", id);
    assertThat((String) notificationsOf(CREW).getFirst().get("body"))
        .contains("ditolak")
        .contains("Kru pengganti tidak ada");
    // A decided request cannot be decided again.
    mockMvc
        .perform(decide(id, "approve", 1))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("STATE_TRANSITION_INVALID"));
  }

  @Test
  void theRequesterCancelsOnlyAPendingRequest() throws Exception {
    UUID id = createId("2027-02-10", "2027-02-12");
    Set<UUID> before = auditIds();

    mockMvc
        .perform(as(CREW, post(PATH + "/" + id + "/cancel")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("CANCELLED"));
    assertSingleAudit(before, "LEAVE_CANCELLED", id);

    mockMvc
        .perform(as(CREW, post(PATH + "/" + id + "/cancel")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("STATE_TRANSITION_INVALID"));
    // A cancelled request no longer blocks the same dates.
    createId("2027-02-10", "2027-02-12");
  }

  @Test
  void crewMembersSeeOnlyTheirOwnRequests() throws Exception {
    UUID id = createId("2027-02-10", "2027-02-12");

    mockMvc.perform(as(OTHER_CREW, get(PATH + "/" + id))).andExpect(status().isNotFound());
    mockMvc
        .perform(as(OTHER_CREW, post(PATH + "/" + id + "/cancel")))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(as(OTHER_CREW, get(PATH)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content.length()").value(0));
    mockMvc
        .perform(as(OTHER_CREW, get(PATH + "?crewMemberId=" + crewId("AD-1003"))))
        .andExpect(status().isBadRequest());
    mockMvc
        .perform(as(CREW, get(PATH)))
        .andExpect(jsonPath("$.content.length()").value(1))
        .andExpect(jsonPath("$.content[0].id").value(id.toString()));
    mockMvc
        .perform(as(CREW, post(PATH + "/" + id + "/approve")).header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isForbidden());
  }

  @Test
  void schedulersFilterTheList() throws Exception {
    UUID pending = createId("2027-02-10", "2027-02-12");
    UUID cancelled = createId("2027-03-10", "2027-03-12");
    mockMvc.perform(as(CREW, post(PATH + "/" + cancelled + "/cancel"))).andExpect(status().isOk());

    mockMvc
        .perform(as(SCHEDULER, get(PATH + "?status=PENDING")))
        .andExpect(jsonPath("$.content.length()").value(1))
        .andExpect(jsonPath("$.content[0].id").value(pending.toString()));
    mockMvc
        .perform(as(SCHEDULER, get(PATH + "?from=2027-03-01&to=2027-03-31")))
        .andExpect(jsonPath("$.content.length()").value(1))
        .andExpect(jsonPath("$.content[0].id").value(cancelled.toString()));
    mockMvc
        .perform(as(SCHEDULER, get(PATH + "?crewMemberId=" + crewId("AD-1007"))))
        .andExpect(jsonPath("$.content.length()").value(0));
    mockMvc
        .perform(as(SCHEDULER, get(PATH + "/" + pending)))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.ETAG, "\"0\""));
  }
}
