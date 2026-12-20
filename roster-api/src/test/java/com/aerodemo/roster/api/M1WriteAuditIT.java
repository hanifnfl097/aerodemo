package com.aerodemo.roster.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.AbstractApiIT;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

/**
 * PRD 15.2 for the write endpoints of M1: each successful write leaves exactly one audit row with
 * the right action, a failed write leaves none.
 */
class M1WriteAuditIT extends AbstractApiIT {

  private UUID id(MvcResult result) {
    return UUID.fromString(read(result, "$.id"));
  }

  @Test
  void users() throws Exception {
    MvcResult created =
        mockMvc
            .perform(
                withJson(
                    as(ADMIN, post("/api/v1/users")),
                    Map.of(
                        "username", "scheduler9",
                        "password", "kata-sandi-panjang",
                        "role", "SCHEDULER")))
            .andExpect(status().isCreated())
            .andReturn();
    UUID user = id(created);
    Map<String, Object> audit = assertSingleAudit("USER_CREATED", user);
    assertThat(audit).containsEntry("entity_type", "USER").containsEntry("actor_username", ADMIN);
    assertThat((String) audit.get("after_json")).doesNotContain("kata-sandi").doesNotContain("$2");

    Set<UUID> before = auditIds();
    mockMvc
        .perform(
            withJson(as(ADMIN, patch("/api/v1/users/" + user)), Map.of("enabled", false))
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isOk());
    assertThat((String) assertSingleAudit(before, "USER_UPDATED", user).get("before_json"))
        .contains("\"enabled\": true");

    before = auditIds();
    mockMvc
        .perform(
            withJson(as(ADMIN, patch("/api/v1/users/" + user)), Map.of("enabled", true))
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isConflict());
    assertNoNewAudit(before);
  }

  @Test
  void airports() throws Exception {
    Map<String, Object> body = new HashMap<>();
    body.put("iataCode", "LOP");
    body.put("icaoCode", "WADL");
    body.put("name", "Bandara Fiktif");
    body.put("city", "Kota Fiktif");
    body.put("timezone", "Asia/Makassar");
    UUID airport =
        id(
            mockMvc
                .perform(withJson(as(ADMIN, post("/api/v1/airports")), body))
                .andExpect(status().isCreated())
                .andReturn());
    assertThat(assertSingleAudit("AIRPORT_CREATED", airport))
        .containsEntry("entity_type", "AIRPORT");

    Set<UUID> before = auditIds();
    body.put("name", "Bandara Fiktif Baru");
    mockMvc
        .perform(
            withJson(as(ADMIN, put("/api/v1/airports/" + airport)), body)
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isOk());
    assertSingleAudit(before, "AIRPORT_UPDATED", airport);
  }

  @Test
  void aircraftTypesAndComplements() throws Exception {
    UUID type =
        id(
            mockMvc
                .perform(
                    withJson(
                        as(ADMIN, post("/api/v1/aircraft-types")),
                        Map.of("code", "Z738", "name", "Tipe Fiktif")))
                .andExpect(status().isCreated())
                .andReturn());
    assertThat(assertSingleAudit("AIRCRAFT_TYPE_CREATED", type))
        .containsEntry("entity_type", "AIRCRAFT_TYPE");

    Set<UUID> before = auditIds();
    mockMvc
        .perform(
            withJson(
                    as(ADMIN, put("/api/v1/aircraft-types/" + type)),
                    Map.of("code", "Z738", "name", "Tipe Fiktif Dua"))
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isOk());
    assertSingleAudit(before, "AIRCRAFT_TYPE_UPDATED", type);

    before = auditIds();
    mockMvc
        .perform(
            withJson(
                    as(ADMIN, put("/api/v1/aircraft-types/" + type + "/complements")),
                    List.of(Map.of("position", "CAPTAIN", "requiredCount", 1)))
                .header(HttpHeaders.IF_MATCH, "\"1\""))
        .andExpect(status().isOk());
    assertThat((String) assertSingleAudit(before, "COMPLEMENTS_REPLACED", type).get("after_json"))
        .contains("CAPTAIN");
  }

  @Test
  void crewMembers() throws Exception {
    Map<String, Object> body = new HashMap<>();
    body.put("employeeNo", "AD-1031");
    body.put("fullName", "Nama Fiktif");
    body.put("roleGroup", "CABIN");
    body.put("position", "FLIGHT_ATTENDANT");
    body.put("baseAirportId", airportId("CGK"));
    body.put("hiredOn", "2026-11-01");
    UUID crew =
        id(
            mockMvc
                .perform(withJson(as(ADMIN, post("/api/v1/crew-members")), body))
                .andExpect(status().isCreated())
                .andReturn());
    assertThat(assertSingleAudit("CREW_CREATED", crew)).containsEntry("entity_type", "CREW_MEMBER");

    Set<UUID> before = auditIds();
    body.put("fullName", "Nama Fiktif Baru");
    mockMvc
        .perform(
            withJson(as(ADMIN, put("/api/v1/crew-members/" + crew)), body)
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isOk());
    assertSingleAudit(before, "CREW_UPDATED", crew);
  }

  /** Sub-records are audited on the crew member (PRD 15.2, entity_type CREW_MEMBER). */
  @Test
  void qualificationsCredentialsAndAbsences() throws Exception {
    UUID crew = crewId("AD-1004");
    String base = "/api/v1/crew-members/" + crew;

    Set<UUID> before = auditIds();
    UUID qualification =
        id(
            mockMvc
                .perform(
                    withJson(
                        as(ADMIN, post(base + "/qualifications")),
                        Map.of(
                            "aircraftTypeId", aircraftTypeId("A320"), "validFrom", "2031-01-01")))
                .andExpect(status().isCreated())
                .andReturn());
    assertSingleAudit(before, "QUALIFICATION_ADDED", crew);

    before = auditIds();
    mockMvc
        .perform(
            as(ADMIN, delete(base + "/qualifications/" + qualification))
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isNoContent());
    assertThat((String) assertSingleAudit(before, "QUALIFICATION_REMOVED", crew).get("before_json"))
        .contains(qualification.toString());

    before = auditIds();
    Map<String, Object> credential =
        new HashMap<>(
            Map.of("type", "LICENSE", "validFrom", "2027-01-01", "validUntil", "2029-01-01"));
    UUID credentialId =
        id(
            mockMvc
                .perform(withJson(as(ADMIN, post(base + "/credentials")), credential))
                .andExpect(status().isCreated())
                .andReturn());
    assertSingleAudit(before, "CREDENTIAL_CREATED", crew);

    before = auditIds();
    credential.put("validUntil", "2030-01-01");
    mockMvc
        .perform(
            withJson(as(ADMIN, put(base + "/credentials/" + credentialId)), credential)
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isOk());
    assertSingleAudit(before, "CREDENTIAL_UPDATED", crew);

    before = auditIds();
    UUID absence =
        id(
            mockMvc
                .perform(
                    withJson(
                        as(SCHEDULER, post(base + "/absences")),
                        Map.of(
                            "type",
                            "TRAINING",
                            "startDate",
                            "2027-03-01",
                            "endDate",
                            "2027-03-02")))
                .andExpect(status().isCreated())
                .andReturn());
    assertThat(assertSingleAudit(before, "ABSENCE_CREATED", crew))
        .containsEntry("actor_username", SCHEDULER);

    before = auditIds();
    mockMvc
        .perform(
            as(SCHEDULER, delete(base + "/absences/" + absence))
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isNoContent());
    assertSingleAudit(before, "ABSENCE_DELETED", crew);
  }
}
