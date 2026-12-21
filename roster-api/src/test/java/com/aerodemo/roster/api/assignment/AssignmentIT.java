package com.aerodemo.roster.api.assignment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.RosterFixtures;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

/** PRD 13.5: manual assignments with position and slot checks only (M2). */
class AssignmentIT extends RosterFixtures {

  @Test
  void createCopiesThePairingSpanAndWritesOneAuditRow() throws Exception {
    UUID pairing = pairingId("P2701-T1-1");
    MvcResult result =
        mockMvc
            .perform(
                withJson(
                    as(SCHEDULER, post("/api/v1/assignments")),
                    assignmentBody(pairing, crewId("AD-1003"), "CAPTAIN", 1)))
            .andExpect(status().isCreated())
            .andExpect(header().string(HttpHeaders.ETAG, "\"0\""))
            .andExpect(header().exists(HttpHeaders.LOCATION))
            .andExpect(header().doesNotExist("Idempotent-Replayed"))
            .andExpect(jsonPath("$.source").value("MANUAL"))
            .andExpect(jsonPath("$.spanStart").value("2027-01-04T00:00:00Z"))
            .andExpect(jsonPath("$.spanEnd").value("2027-01-04T06:15:00Z"))
            .andExpect(jsonPath("$.warnings.length()").value(0))
            .andReturn();
    UUID id = UUID.fromString(read(result, "$.id"));
    Map<String, Object> audit = assertSingleAudit("ASSIGNMENT_CREATED", id);
    assertThat(audit)
        .containsEntry("entity_type", "ASSIGNMENT")
        .containsEntry("roster_period_id", periodId())
        .containsEntry("actor_username", SCHEDULER);
    assertThat((String) audit.get("after_json")).doesNotContain("changeReason");
    assertThat(
            jdbc.queryForObject("select created_by from assignments where id = ?", UUID.class, id))
        .isEqualTo(userId(SCHEDULER));
  }

  @Test
  void positionAndSlotMustFitTheComplement() throws Exception {
    UUID pairing = pairingId("P2701-T1-1");
    expectInvalid(assignmentBody(pairing, crewId("AD-1003"), "CAPTAIN", 2), "slotNo");
    expectInvalid(assignmentBody(pairing, crewId("AD-1003"), "CAPTAIN", 0), "slotNo");
    expectInvalid(assignmentBody(UUID.randomUUID(), crewId("AD-1003"), "CAPTAIN", 1), "pairingId");
    expectInvalid(assignmentBody(pairing, UUID.randomUUID(), "CAPTAIN", 1), "crewMemberId");
    jdbc.update("delete from aircraft_type_complements where position = 'PURSER'");
    expectInvalid(assignmentBody(pairing, crewId("AD-1013"), "PURSER", 1), "position");
    assertThat(auditIds()).isEmpty();
  }

  @Test
  void sameSlotOrSameCrewTwiceConflicts() throws Exception {
    UUID pairing = pairingId("P2701-T1-1");
    assign(pairing, "AD-1003", "CAPTAIN", 1);
    Set<UUID> before = auditIds();
    mockMvc
        .perform(
            withJson(
                as(SCHEDULER, post("/api/v1/assignments")),
                assignmentBody(pairing, crewId("AD-1004"), "CAPTAIN", 1)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));
    mockMvc
        .perform(
            withJson(
                as(SCHEDULER, post("/api/v1/assignments")),
                assignmentBody(pairing, crewId("AD-1003"), "FLIGHT_ATTENDANT", 1)))
        .andExpect(status().isConflict());
    assertNoNewAudit(before);
  }

  /** T6: the database refuses the overlap; the API names both pairings (PRD 13.5 step 7). */
  @Test
  void overlappingPairingsAreRejectedWithAnExplanation() throws Exception {
    assign(pairingId("P2701-T6-A"), "AD-1001", "CAPTAIN", 1);
    Set<UUID> before = auditIds();

    mockMvc
        .perform(
            withJson(
                as(SCHEDULER, post("/api/v1/assignments")),
                assignmentBody(pairingId("P2701-T6-B"), crewId("AD-1001"), "CAPTAIN", 1)))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("ASSIGNMENT_REJECTED"))
        .andExpect(jsonPath("$.violations.length()").value(1))
        .andExpect(jsonPath("$.violations[0].code").value("ASSIGNMENT_OVERLAP"))
        .andExpect(jsonPath("$.violations[0].severity").value("ERROR"))
        .andExpect(jsonPath("$.violations[0].ruleId").value("R12"))
        .andExpect(jsonPath("$.violations[0].pairingIds.length()").value(2))
        .andExpect(
            jsonPath("$.violations[0].message")
                .value(
                    Matchers.allOf(
                        Matchers.containsString("(AD-1001)"),
                        Matchers.containsString("P2701-T6-B"),
                        Matchers.containsString("P2701-T6-A"))));
    assertNoNewAudit(before);
  }

  @Test
  void validateIsADryRunThatAlwaysAnswers200() throws Exception {
    mockMvc
        .perform(
            withJson(
                as(SCHEDULER, post("/api/v1/assignments/validate")),
                assignmentBody(pairingId("P2701-T1-1"), crewId("AD-1003"), "CAPTAIN", 1)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.allowed").value(true))
        .andExpect(jsonPath("$.errors").value(0))
        .andExpect(jsonPath("$.warnings").value(0))
        .andExpect(jsonPath("$.violations.length()").value(0));
    assertThat(jdbc.queryForObject("select count(*) from assignments", Integer.class)).isZero();
    assertThat(auditIds()).isEmpty();
  }

  @Test
  void updateChangesTheCrewMember() throws Exception {
    UUID id =
        UUID.fromString(read(assign(pairingId("P2701-T1-1"), "AD-1003", "CAPTAIN", 1), "$.id"));
    Set<UUID> before = auditIds();

    mockMvc
        .perform(
            withJson(
                as(SCHEDULER, put("/api/v1/assignments/" + id)),
                Map.of("crewMemberId", crewId("AD-1004"))))
        .andExpect(status().isPreconditionRequired());
    mockMvc
        .perform(
            withJson(
                    as(SCHEDULER, put("/api/v1/assignments/" + id)),
                    Map.of("crewMemberId", crewId("AD-1004")))
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.ETAG, "\"1\""))
        .andExpect(jsonPath("$.crewMemberId").value(crewId("AD-1004").toString()));
    Map<String, Object> audit = assertSingleAudit(before, "ASSIGNMENT_UPDATED", id);
    assertThat((String) audit.get("before_json")).contains(crewId("AD-1003").toString());
    assertThat((String) audit.get("after_json")).contains(crewId("AD-1004").toString());

    mockMvc
        .perform(
            withJson(
                    as(SCHEDULER, put("/api/v1/assignments/" + id)),
                    Map.of("crewMemberId", crewId("AD-1005")))
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
    mockMvc
        .perform(
            withJson(
                    as(SCHEDULER, put("/api/v1/assignments/" + UUID.randomUUID())),
                    Map.of("crewMemberId", crewId("AD-1005")))
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isNotFound());
  }

  @Test
  void deleteRemovesTheAssignment() throws Exception {
    UUID id =
        UUID.fromString(read(assign(pairingId("P2701-T1-1"), "AD-1003", "CAPTAIN", 1), "$.id"));
    Set<UUID> before = auditIds();
    mockMvc
        .perform(
            as(SCHEDULER, delete("/api/v1/assignments/" + id))
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isNoContent());
    assertThat(assertSingleAudit(before, "ASSIGNMENT_DELETED", id))
        .containsEntry("after_json", null);
    mockMvc
        .perform(
            as(SCHEDULER, delete("/api/v1/assignments/" + id))
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isNotFound());
  }

  /**
   * PRD 13.5 step 2 and PRD 12: PUBLISHED without a reason is PERIOD_NOT_EDITABLE, with a too short
   * one VALIDATION_FAILED; ARCHIVED takes nothing.
   */
  @Test
  void publishedPeriodNeedsAChangeReasonThatIsAudited() throws Exception {
    UUID pairing = pairingId("P2701-T1-1");
    UUID existing = UUID.fromString(read(assign(pairing, "AD-1003", "CAPTAIN", 1), "$.id"));
    setPeriodStatus("PUBLISHED");

    Map<String, Object> body = assignmentBody(pairing, crewId("AD-1007"), "FIRST_OFFICER", 1);
    mockMvc
        .perform(withJson(as(SCHEDULER, post("/api/v1/assignments")), body))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PERIOD_NOT_EDITABLE"));
    body.put("changeReason", "        ");
    mockMvc
        .perform(withJson(as(SCHEDULER, post("/api/v1/assignments")), body))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PERIOD_NOT_EDITABLE"));
    body.put("changeReason", "abc");
    expectInvalid(body, "changeReason");
    body.put("changeReason", "Kru semula sakit");
    Set<UUID> before = auditIds();
    MvcResult created =
        mockMvc
            .perform(withJson(as(SCHEDULER, post("/api/v1/assignments")), body))
            .andExpect(status().isCreated())
            .andReturn();
    assertThat(
            (String)
                assertSingleAudit(
                        before, "ASSIGNMENT_CREATED", UUID.fromString(read(created, "$.id")))
                    .get("after_json"))
        .contains("\"changeReason\": \"Kru semula sakit\"");

    mockMvc
        .perform(
            as(SCHEDULER, delete("/api/v1/assignments/" + existing))
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PERIOD_NOT_EDITABLE"));
    mockMvc
        .perform(
            as(SCHEDULER, delete("/api/v1/assignments/" + existing))
                .param("changeReason", "abc")
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.details[0].field").value("changeReason"));
    before = auditIds();
    mockMvc
        .perform(
            as(SCHEDULER, delete("/api/v1/assignments/" + existing))
                .param("changeReason", "Ganti jadwal")
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isNoContent());
    assertThat((String) assertSingleAudit(before, "ASSIGNMENT_DELETED", existing).get("after_json"))
        .contains("Ganti jadwal");

    setPeriodStatus("ARCHIVED");
    mockMvc
        .perform(withJson(as(SCHEDULER, post("/api/v1/assignments")), body))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PERIOD_NOT_EDITABLE"));
  }

  @Test
  void listFiltersByPeriodPairingCrewAndTime() throws Exception {
    assign(pairingId("P2701-T1-1"), "AD-1003", "CAPTAIN", 1);
    assign(pairingId("P2701-T1-2"), "AD-1003", "CAPTAIN", 1);
    assign(pairingId("P2701-T1-1"), "AD-1007", "FIRST_OFFICER", 1);

    mockMvc
        .perform(as(ADMIN, get("/api/v1/assignments?periodId=" + periodId())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.page.totalElements").value(3));
    mockMvc
        .perform(as(ADMIN, get("/api/v1/assignments?periodId=" + UUID.randomUUID())))
        .andExpect(jsonPath("$.page.totalElements").value(0));
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/assignments?crewMemberId=" + crewId("AD-1003"))))
        .andExpect(jsonPath("$.page.totalElements").value(2))
        .andExpect(jsonPath("$.content[0].spanStart").value("2027-01-04T00:00:00Z"));
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/assignments?pairingId=" + pairingId("P2701-T1-1"))))
        .andExpect(jsonPath("$.page.totalElements").value(2));
    mockMvc
        .perform(
            as(
                SCHEDULER,
                get("/api/v1/assignments?from=2027-01-05T00:00:00Z&to=2027-01-06T00:00:00Z")))
        .andExpect(jsonPath("$.page.totalElements").value(1));
  }

  private void expectInvalid(Map<String, Object> body, String field) throws Exception {
    mockMvc
        .perform(withJson(as(SCHEDULER, post("/api/v1/assignments")), body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.details[0].field").value(field));
  }
}
