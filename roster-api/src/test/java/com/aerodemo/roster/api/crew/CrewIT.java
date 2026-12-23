package com.aerodemo.roster.api.crew;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.AbstractApiIT;
import com.aerodemo.roster.persistence.demo.DemoDataConstants;
import com.aerodemo.roster.rules.Position;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

/** PRD 13.3: crew members, qualifications, credentials and absences. */
class CrewIT extends AbstractApiIT {

  private Map<String, Object> crewBody(String employeeNo, String roleGroup, String position) {
    Map<String, Object> body = new HashMap<>();
    body.put("employeeNo", employeeNo);
    body.put("fullName", "Nama Fiktif");
    body.put("roleGroup", roleGroup);
    body.put("position", position);
    body.put("baseAirportId", airportId("CGK"));
    body.put("hiredOn", "2026-11-01");
    return body;
  }

  @Test
  void staffListCrewWithFilters() throws Exception {
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/crew-members?roleGroup=COCKPIT&size=50")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.page.totalElements").value(DemoDataConstants.COCKPIT_CREW))
        .andExpect(jsonPath("$.content[0].employeeNo").value("AD-1001"));
    mockMvc
        .perform(as(ADMIN, get("/api/v1/crew-members?position=PURSER")))
        // PRD 19's four pursers plus the reserve ones (ADR 0002).
        .andExpect(
            jsonPath("$.page.totalElements")
                .value(
                    4
                        + (int)
                            DemoDataConstants.RESERVE_POSITIONS.stream()
                                .filter(p -> p == Position.PURSER)
                                .count()));
    mockMvc
        .perform(as(ADMIN, get("/api/v1/crew-members?q=ad-1030")))
        .andExpect(jsonPath("$.content.length()").value(1))
        .andExpect(jsonPath("$.content[0].position").value("FLIGHT_ATTENDANT"));
    mockMvc
        .perform(as(ADMIN, get("/api/v1/crew-members?status=INACTIVE")))
        .andExpect(jsonPath("$.page.totalElements").value(0));
    mockMvc
        .perform(as(ADMIN, get("/api/v1/crew-members?q=%25")))
        .andExpect(jsonPath("$.page.totalElements").value(0));
  }

  @Test
  void searchMatchesNamesCaseInsensitively() throws Exception {
    String name =
        jdbc.queryForObject(
            "select full_name from crew_members where employee_no = 'AD-1002'", String.class);
    String part = name.substring(0, 3).toUpperCase();

    mockMvc
        .perform(as(ADMIN, get("/api/v1/crew-members?q=" + part + "&size=200")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[?(@.employeeNo == 'AD-1002')]").exists());
  }

  @Test
  void adminCreatesCrewMember() throws Exception {
    mockMvc
        .perform(
            withJson(
                as(ADMIN, post("/api/v1/crew-members")),
                crewBody("AD-1100", "CABIN", "FLIGHT_ATTENDANT")))
        .andExpect(status().isCreated())
        .andExpect(header().string(HttpHeaders.ETAG, "\"0\""))
        .andExpect(jsonPath("$.employeeNo").value("AD-1100"))
        .andExpect(jsonPath("$.roleGroup").value("CABIN"))
        .andExpect(jsonPath("$.status").value("ACTIVE"));
  }

  @Test
  void positionMustMatchRoleGroup() throws Exception {
    mockMvc
        .perform(
            withJson(
                as(ADMIN, post("/api/v1/crew-members")), crewBody("AD-1100", "COCKPIT", "PURSER")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.details[0].field").value("position"))
        .andExpect(jsonPath("$.details[0].issue").value("posisi tidak sesuai kelompok peran"));
  }

  @Test
  void crewMemberValidation() throws Exception {
    Map<String, Object> unknownBase = crewBody("AD-1100", "CABIN", "PURSER");
    unknownBase.put("baseAirportId", UUID.randomUUID());
    mockMvc
        .perform(withJson(as(ADMIN, post("/api/v1/crew-members")), unknownBase))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.details[0].field").value("baseAirportId"));

    Map<String, Object> tooLong = crewBody("AD-1100-TOO-LONG", "CABIN", "PURSER");
    mockMvc
        .perform(withJson(as(ADMIN, post("/api/v1/crew-members")), tooLong))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.details[0].field").value("employeeNo"));
  }

  @Test
  void duplicateEmployeeNumberConflicts() throws Exception {
    mockMvc
        .perform(
            withJson(
                as(ADMIN, post("/api/v1/crew-members")), crewBody("AD-1001", "COCKPIT", "CAPTAIN")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));
  }

  @Test
  void adminDeactivatesCrewMemberWithIfMatch() throws Exception {
    UUID id = crewId("AD-1020");
    Map<String, Object> body = crewBody("AD-1020", "CABIN", "FLIGHT_ATTENDANT");
    body.put("status", "INACTIVE");

    mockMvc
        .perform(
            withJson(as(ADMIN, put("/api/v1/crew-members/" + id)), body)
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("INACTIVE"))
        .andExpect(jsonPath("$.fullName").value("Nama Fiktif"))
        .andExpect(header().string(HttpHeaders.ETAG, "\"1\""));
    mockMvc
        .perform(
            withJson(as(ADMIN, put("/api/v1/crew-members/" + id)), body)
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.currentVersion").value(1));
  }

  @Test
  void renamingToAnExistingEmployeeNumberConflicts() throws Exception {
    mockMvc
        .perform(
            withJson(
                    as(ADMIN, put("/api/v1/crew-members/" + crewId("AD-1020"))),
                    crewBody("AD-1021", "CABIN", "FLIGHT_ATTENDANT"))
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));
  }

  @Test
  void crewSeesOwnDetail() throws Exception {
    mockMvc
        .perform(as(CREW, get("/api/v1/crew-members/" + crewId("AD-1003"))))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.ETAG, "\"0\""))
        .andExpect(jsonPath("$.employeeNo").value("AD-1003"))
        .andExpect(jsonPath("$.position").value("CAPTAIN"));
  }

  @Test
  void qualificationsCanBeAddedAndDeleted() throws Exception {
    UUID crew = crewId("AD-1010");
    mockMvc
        .perform(as(CREW, get("/api/v1/crew-members/" + crewId("AD-1003") + "/qualifications")))
        .andExpect(jsonPath("$[0].validFrom").value("2020-01-01"));
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/crew-members/" + crew + "/qualifications")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].validFrom").value("2027-01-10"))
        .andExpect(jsonPath("$[0].validUntil").doesNotExist());

    Map<String, Object> body = new HashMap<>();
    body.put("aircraftTypeId", aircraftTypeId("A320"));
    body.put("validFrom", "2026-01-01");
    body.put("validUntil", "2027-01-09");
    MvcResult created =
        mockMvc
            .perform(
                withJson(as(ADMIN, post("/api/v1/crew-members/" + crew + "/qualifications")), body))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.validUntil").value("2027-01-09"))
            .andReturn();
    String qualificationId = read(created, "$.id");

    mockMvc
        .perform(
            withJson(as(ADMIN, post("/api/v1/crew-members/" + crew + "/qualifications")), body))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));

    String path = "/api/v1/crew-members/" + crew + "/qualifications/" + qualificationId;
    mockMvc.perform(as(ADMIN, delete(path))).andExpect(status().isPreconditionRequired());
    mockMvc
        .perform(as(ADMIN, delete(path)).header(HttpHeaders.IF_MATCH, "\"3\""))
        .andExpect(status().isConflict());
    mockMvc
        .perform(as(ADMIN, delete(path)).header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isNoContent());
    mockMvc
        .perform(as(ADMIN, delete(path)).header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isNotFound());
  }

  @Test
  void qualificationOfAnotherCrewMemberIsNotFoundUnderThisPath() throws Exception {
    UUID qualification =
        jdbc.queryForObject(
            "select id from crew_qualifications where crew_member_id = ?",
            UUID.class,
            crewId("AD-1001"));

    mockMvc
        .perform(
            as(
                    ADMIN,
                    delete(
                        "/api/v1/crew-members/"
                            + crewId("AD-1002")
                            + "/qualifications/"
                            + qualification))
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isNotFound());
  }

  @Test
  void qualificationValidation() throws Exception {
    UUID crew = crewId("AD-1010");
    Map<String, Object> body = new HashMap<>();
    body.put("aircraftTypeId", aircraftTypeId("A320"));
    body.put("validFrom", "2027-02-01");
    body.put("validUntil", "2027-02-01");
    mockMvc
        .perform(
            withJson(as(ADMIN, post("/api/v1/crew-members/" + crew + "/qualifications")), body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.details[0].field").value("validUntil"));

    body.put("aircraftTypeId", UUID.randomUUID());
    body.put("validUntil", null);
    mockMvc
        .perform(
            withJson(as(ADMIN, post("/api/v1/crew-members/" + crew + "/qualifications")), body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.details[0].field").value("aircraftTypeId"));

    mockMvc
        .perform(
            withJson(
                as(ADMIN, post("/api/v1/crew-members/" + UUID.randomUUID() + "/qualifications")),
                body))
        .andExpect(status().isNotFound());
  }

  /** T3: medical of AD-1007 ends 20 January 2027; today is 5 January 2027 in Jakarta. */
  @Test
  void credentialsShowDaysUntilExpiryInCalendarZone() throws Exception {
    UUID crew = crewId("AD-1007");
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/crew-members/" + crew + "/credentials")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(3))
        .andExpect(jsonPath("$[?(@.type == 'MEDICAL')].daysUntilExpiry").value(15))
        .andExpect(
            jsonPath("$[?(@.type == 'LICENSE')].referenceNo")
                .value(org.hamcrest.Matchers.hasItem(org.hamcrest.Matchers.startsWith("LIC-"))));

    // 2027-01-05T17:00Z is already 6 January in Jakarta (UTC+7).
    clock.set(java.time.Instant.parse("2027-01-05T17:00:00Z"));
    forgetTokens();
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/crew-members/" + crew + "/credentials")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[?(@.type == 'MEDICAL')].daysUntilExpiry").value(14));

    clock.advance(Duration.ofDays(20));
    forgetTokens();
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/crew-members/" + crew + "/credentials")))
        .andExpect(jsonPath("$[?(@.type == 'MEDICAL')].daysUntilExpiry").value(-6));
  }

  @Test
  void adminAddsAndRenewsCredential() throws Exception {
    UUID crew = crewId("AD-1015");
    Map<String, Object> body = new HashMap<>();
    body.put("type", "SEP_TRAINING");
    body.put("validFrom", "2027-01-01");
    body.put("validUntil", "2027-12-31");
    body.put("referenceNo", "SEP-0001");
    MvcResult created =
        mockMvc
            .perform(
                withJson(as(ADMIN, post("/api/v1/crew-members/" + crew + "/credentials")), body))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.daysUntilExpiry").value(360))
            .andReturn();
    String credentialId = read(created, "$.id");

    body.put("validUntil", "2028-12-31");
    String path = "/api/v1/crew-members/" + crew + "/credentials/" + credentialId;
    mockMvc
        .perform(withJson(as(ADMIN, put(path)), body))
        .andExpect(status().isPreconditionRequired());
    mockMvc
        .perform(withJson(as(ADMIN, put(path)), body).header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.validUntil").value("2028-12-31"))
        .andExpect(header().string(HttpHeaders.ETAG, "\"1\""));

    body.put("validUntil", "2026-12-31");
    mockMvc
        .perform(withJson(as(ADMIN, put(path)), body).header(HttpHeaders.IF_MATCH, "\"1\""))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.details[0].field").value("validUntil"));
  }

  @Test
  void absencesFilterByInclusiveDateRange() throws Exception {
    UUID crew = crewId("AD-1009");
    String path = "/api/v1/crew-members/" + crew + "/absences";

    mockMvc
        .perform(as(SCHEDULER, get(path)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].startDate").value("2027-01-12"))
        .andExpect(jsonPath("$[0].endDate").value("2027-01-14"));
    mockMvc
        .perform(as(SCHEDULER, get(path + "?from=2027-01-14&to=2027-01-20")))
        .andExpect(jsonPath("$.length()").value(1));
    mockMvc
        .perform(as(SCHEDULER, get(path + "?from=2027-01-15")))
        .andExpect(jsonPath("$.length()").value(0));
    mockMvc
        .perform(as(SCHEDULER, get(path + "?to=2027-01-11")))
        .andExpect(jsonPath("$.length()").value(0));
    mockMvc
        .perform(as(SCHEDULER, get(path + "?from=2027-01-20&to=2027-01-10")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.details[0].field").value("to"));
    mockMvc
        .perform(as(SCHEDULER, get(path + "?from=kemarin")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
  }

  @Test
  void schedulerAddsAndDeletesAbsence() throws Exception {
    UUID crew = crewId("AD-1009");
    String path = "/api/v1/crew-members/" + crew + "/absences";
    Map<String, Object> body = new HashMap<>();
    body.put("type", "TRAINING");
    body.put("startDate", "2027-01-20");
    body.put("endDate", "2027-01-21");
    body.put("note", "Pelatihan simulator");

    MvcResult created =
        mockMvc
            .perform(withJson(as(SCHEDULER, post(path)), body))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.type").value("TRAINING"))
            .andExpect(jsonPath("$.leaveRequestId").doesNotExist())
            .andReturn();
    String absenceId = read(created, "$.id");

    mockMvc
        .perform(
            as(SCHEDULER, delete(path + "/" + absenceId)).header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isNoContent());
    mockMvc.perform(as(SCHEDULER, get(path))).andExpect(jsonPath("$.length()").value(1));
  }

  @Test
  void overlappingAbsenceIsADuplicate() throws Exception {
    UUID crew = crewId("AD-1009");
    Map<String, Object> body = new HashMap<>();
    body.put("type", "SICK");
    body.put("startDate", "2027-01-14");
    body.put("endDate", "2027-01-16");

    mockMvc
        .perform(withJson(as(ADMIN, post("/api/v1/crew-members/" + crew + "/absences")), body))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));
  }

  @Test
  void absenceEndBeforeStartIsInvalid() throws Exception {
    Map<String, Object> body = new HashMap<>();
    body.put("type", "SICK");
    body.put("startDate", "2027-01-16");
    body.put("endDate", "2027-01-15");

    mockMvc
        .perform(
            withJson(
                as(ADMIN, post("/api/v1/crew-members/" + crewId("AD-1009") + "/absences")), body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.details[0].field").value("endDate"));
  }

  @Test
  void crewSeesOwnAbsencesAndCredentials() throws Exception {
    UUID own = crewId("AD-1003");
    mockMvc
        .perform(as(CREW, get("/api/v1/crew-members/" + own + "/credentials")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(3));
    mockMvc
        .perform(as(CREW, get("/api/v1/crew-members/" + own + "/absences")))
        .andExpect(status().isOk());
  }
}
