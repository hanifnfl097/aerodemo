package com.aerodemo.roster.api.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.RosterFixtures;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

/**
 * PRD 13.5 step 2 and 18.2: on a PUBLISHED period every change of an assignment notifies the crew
 * before and after the change with ASSIGNMENT_CHANGED; on a DRAFT period nobody is notified.
 */
class PublishedChangesIT extends RosterFixtures {

  private static final String REASON = "Kru semula sakit";

  /** First eligible captain other than AD-1003, as the candidates endpoint ranks them. */
  private String otherEligibleCaptain(UUID pairing) throws Exception {
    String body =
        body(
            mockMvc
                .perform(
                    as(
                        SCHEDULER,
                        get("/api/v1/pairings/" + pairing + "/candidates?position=CAPTAIN")))
                .andExpect(status().isOk())
                .andReturn());
    List<String> eligible =
        JsonPath.<List<String>>read(body, "$[?(@.eligible == true)].employeeNo").stream()
            .filter(e -> !e.equals("AD-1003"))
            .toList();
    assertThat(eligible).as(body).isNotEmpty();
    return eligible.getFirst();
  }

  @Test
  void draftChangesNotifyNobody() throws Exception {
    assign(pairingId("P2701-T1-1"), "AD-1003", "CAPTAIN", 1);

    assertThat(jdbc.queryForObject("select count(*) from notifications", Integer.class)).isZero();
  }

  @Test
  void createUpdateAndDeleteNotifyTheCrewBeforeAndAfter() throws Exception {
    UUID pairing = createPairing("P2701-N1", roundTripLegs("N", 20));
    // Candidates are ranked for a free slot, so ask before the slot is taken.
    String replacement = otherEligibleCaptain(pairing);
    UUID captainSlot = UUID.fromString(read(assign(pairing, "AD-1003", "CAPTAIN", 1), "$.id"));
    setPeriodStatus("PUBLISHED");

    // Create: the new crew member is told.
    Map<String, Object> body = assignmentBody(pairing, crewId("AD-1007"), "FIRST_OFFICER", 1);
    body.put("changeReason", REASON);
    UUID firstOfficer =
        UUID.fromString(
            read(
                mockMvc
                    .perform(withJson(as(SCHEDULER, post("/api/v1/assignments")), body))
                    .andExpect(status().isCreated())
                    .andReturn(),
                "$.id"));
    List<Map<String, Object>> fo = notificationsOf("ad-1007");
    assertThat(fo).hasSize(1);
    assertChange(fo.getFirst(), "ADDED", firstOfficer);
    assertThat((String) fo.getFirst().get("body"))
        .isEqualTo(
            "Anda ditugaskan sebagai Kopilot pada pairing P2701-N1 tanggal "
                + jdbc.queryForObject(
                    "select (span_start at time zone 'Asia/Jakarta')::date::text from pairings"
                        + " where id = ?",
                    String.class,
                    pairing)
                + ". Alasan: "
                + REASON);

    // Update: the crew member taken off and the one put on are both told.
    mockMvc
        .perform(
            withJson(
                as(SCHEDULER, put("/api/v1/assignments/" + captainSlot))
                    .header(HttpHeaders.IF_MATCH, "\"0\""),
                Map.of("crewMemberId", crewId(replacement), "changeReason", REASON)))
        .andExpect(status().isOk());
    List<Map<String, Object>> removed = notificationsOf("ad-1003");
    assertThat(removed).hasSize(1);
    assertChange(removed.getFirst(), "REMOVED", captainSlot);
    assertThat((String) removed.getFirst().get("body")).startsWith("Penugasan Anda sebagai Kapten");
    List<Map<String, Object>> added = notificationsOf(replacement.toLowerCase());
    assertThat(added).hasSize(1);
    assertChange(added.getFirst(), "ADDED", captainSlot);

    // Delete: the crew member taken off is told.
    mockMvc
        .perform(
            as(SCHEDULER, delete("/api/v1/assignments/" + firstOfficer))
                .param("changeReason", REASON)
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isNoContent());
    List<Map<String, Object>> foAfter = notificationsOf("ad-1007");
    assertThat(foAfter).hasSize(2);
    assertChange(foAfter.get(1), "REMOVED", firstOfficer);

    assertThat(jdbc.queryForObject("select count(*) from notifications", Integer.class))
        .isEqualTo(4);
  }

  /**
   * Cabin crew are told their position as "Pramugari/a", as the web app shows it (ADR 0002 item
   * 88).
   */
  @Test
  void cabinCrewAreToldTheirPositionAsPramugari() throws Exception {
    UUID pairing = createPairing("P2701-N1", roundTripLegs("N", 20));
    String attendant =
        jdbc.queryForObject(
            "select employee_no from crew_members where position = 'FLIGHT_ATTENDANT'"
                + " and status = 'ACTIVE' order by employee_no limit 1",
            String.class);
    setPeriodStatus("PUBLISHED");

    Map<String, Object> body = assignmentBody(pairing, crewId(attendant), "FLIGHT_ATTENDANT", 1);
    body.put("changeReason", REASON);
    mockMvc
        .perform(withJson(as(SCHEDULER, post("/api/v1/assignments")), body))
        .andExpect(status().isCreated());

    List<Map<String, Object>> notes = notificationsOf(attendant.toLowerCase());
    assertThat(notes).hasSize(1);
    assertThat((String) notes.getFirst().get("body"))
        .startsWith("Anda ditugaskan sebagai Pramugari/a pada pairing P2701-N1 tanggal ");
  }

  /** A rejected change leaves no notification: it shares the transaction of the change. */
  @Test
  void rejectedChangesNotifyNobody() throws Exception {
    UUID pairing = pairingId("P2701-T1-1");
    setPeriodStatus("PUBLISHED");
    Map<String, Object> body = assignmentBody(pairing, crewId("AD-1003"), "CAPTAIN", 1);
    mockMvc
        .perform(withJson(as(SCHEDULER, post("/api/v1/assignments")), body))
        .andExpect(status().isConflict());
    body.put("changeReason", REASON);
    body.put("slotNo", 9);
    mockMvc
        .perform(withJson(as(SCHEDULER, post("/api/v1/assignments")), body))
        .andExpect(status().isBadRequest());

    assertThat(jdbc.queryForObject("select count(*) from notifications", Integer.class)).isZero();
  }

  private static void assertChange(Map<String, Object> n, String change, UUID assignmentId) {
    assertThat(n).containsEntry("type", "ASSIGNMENT_CHANGED").containsEntry("dedup_key", null);
    assertThat((String) n.get("title")).startsWith("Perubahan jadwal pairing P2701-");
    String payload = (String) n.get("payload");
    assertThat(JsonPath.<String>read(payload, "$.change")).isEqualTo(change);
    assertThat(JsonPath.<String>read(payload, "$.assignmentId")).isEqualTo(assignmentId.toString());
    assertThat((String) n.get("body")).endsWith("Alasan: " + REASON);
  }
}
