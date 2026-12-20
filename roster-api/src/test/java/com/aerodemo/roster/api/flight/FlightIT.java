package com.aerodemo.roster.api.flight;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.RosterFixtures;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

/** PRD 13.4: flights of a roster period. */
class FlightIT extends RosterFixtures {

  @Test
  void listFiltersByPeriodTimeAndPairingMembership() throws Exception {
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/flights?periodId=" + periodId() + "&size=1")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.page.totalElements").value(128))
        .andExpect(jsonPath("$.content[0].pairingId").isNotEmpty());
    mockMvc
        .perform(as(ADMIN, get("/api/v1/flights?unassigned=true")))
        .andExpect(jsonPath("$.page.totalElements").value(0));
    UUID loose = createFlight("ZX1", "CGK", "SUB", "2027-01-20T01:00:00Z", "2027-01-20T02:30:00Z");
    mockMvc
        .perform(as(ADMIN, get("/api/v1/flights?unassigned=true")))
        .andExpect(jsonPath("$.page.totalElements").value(1))
        .andExpect(jsonPath("$.content[0].id").value(loose.toString()))
        .andExpect(jsonPath("$.content[0].pairingId").doesNotExist());
    mockMvc
        .perform(as(ADMIN, get("/api/v1/flights?unassigned=false")))
        .andExpect(jsonPath("$.page.totalElements").value(128));
    mockMvc
        .perform(
            as(ADMIN, get("/api/v1/flights?from=2027-01-20T01:00:00Z&to=2027-01-20T01:00:01Z")))
        .andExpect(jsonPath("$.content[?(@.flightNo == 'ZX1')]").exists());
    mockMvc
        .perform(
            as(ADMIN, get("/api/v1/flights?from=2027-01-20T00:00:00Z&to=2027-01-19T00:00:00Z")))
        .andExpect(status().isBadRequest());
  }

  @Test
  void createReturnsFlightWithOneAuditRow() throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                withJson(
                    as(SCHEDULER, post("/api/v1/flights")),
                    flightBody(
                        "ZX1", "CGK", "SUB", "2027-01-20T01:00:00Z", "2027-01-20T02:30:00Z")))
            .andExpect(status().isCreated())
            .andExpect(header().string(HttpHeaders.ETAG, "\"0\""))
            .andExpect(jsonPath("$.status").value("SCHEDULED"))
            .andReturn();
    UUID id = UUID.fromString(read(result, "$.id"));
    assertThat(assertSingleAudit("FLIGHT_CREATED", id))
        .containsEntry("entity_type", "FLIGHT")
        .containsEntry("roster_period_id", periodId());
  }

  @Test
  void createRejectsBadRouteTimesAndDates() throws Exception {
    expectInvalid(
        flightBody("ZX1", "CGK", "CGK", "2027-01-20T01:00:00Z", "2027-01-20T02:30:00Z"),
        "destinationId");
    expectInvalid(
        flightBody("ZX1", "CGK", "SUB", "2027-01-20T01:00:00Z", "2027-01-20T01:00:00Z"),
        "schedArrival");
    // 31 Jan 17:30 UTC is 1 Feb 00:30 WIB: outside the period in calendar-zone terms.
    expectInvalid(
        flightBody("ZX1", "CGK", "SUB", "2027-01-31T17:30:00Z", "2027-01-31T19:00:00Z"),
        "schedDeparture");
    expectInvalid(
        flightBody("ZX1", "CGK", "SUB", "2027-01-31T15:00:00Z", "2027-01-31T17:30:00Z"),
        "schedArrival");
    Map<String, Object> unknownPeriod =
        flightBody("ZX1", "CGK", "SUB", "2027-01-20T01:00:00Z", "2027-01-20T02:30:00Z");
    unknownPeriod.put("periodId", UUID.randomUUID());
    expectInvalid(unknownPeriod, "periodId");
    Map<String, Object> badNumber =
        flightBody("zx 1", "CGK", "SUB", "2027-01-20T01:00:00Z", "2027-01-20T02:30:00Z");
    expectInvalid(badNumber, "flightNo");
    assertThat(auditIds()).isEmpty();
  }

  @Test
  void sameNumberAndDepartureConflicts() throws Exception {
    createFlight("ZX1", "CGK", "SUB", "2027-01-20T01:00:00Z", "2027-01-20T02:30:00Z");
    mockMvc
        .perform(
            withJson(
                as(SCHEDULER, post("/api/v1/flights")),
                flightBody("ZX1", "CGK", "JOG", "2027-01-20T01:00:00Z", "2027-01-20T02:15:00Z")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));
  }

  @Test
  void writesNeedADraftPeriod() throws Exception {
    UUID id = createFlight("ZX1", "CGK", "SUB", "2027-01-20T01:00:00Z", "2027-01-20T02:30:00Z");
    for (String status : new String[] {"PUBLISHED", "ARCHIVED"}) {
      setPeriodStatus(status);
      mockMvc
          .perform(
              withJson(
                  as(SCHEDULER, post("/api/v1/flights")),
                  flightBody("ZX2", "CGK", "SUB", "2027-01-21T01:00:00Z", "2027-01-21T02:30:00Z")))
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value("PERIOD_NOT_EDITABLE"));
      mockMvc
          .perform(as(ADMIN, delete("/api/v1/flights/" + id)).header(HttpHeaders.IF_MATCH, "\"0\""))
          .andExpect(jsonPath("$.code").value("PERIOD_NOT_EDITABLE"));
    }
  }

  @Test
  void updateOfALooseFlightIsAuditedWithBeforeAndAfter() throws Exception {
    UUID id = createFlight("ZX1", "CGK", "SUB", "2027-01-20T01:00:00Z", "2027-01-20T02:30:00Z");
    Set<UUID> before = auditIds();
    Map<String, Object> body =
        flightBody("ZX1", "CGK", "SUB", "2027-01-20T02:00:00Z", "2027-01-20T03:30:00Z");
    body.remove("periodId");

    mockMvc
        .perform(withJson(as(ADMIN, put("/api/v1/flights/" + id)), body))
        .andExpect(status().isPreconditionRequired());
    mockMvc
        .perform(
            withJson(as(ADMIN, put("/api/v1/flights/" + id)), body)
                .header(HttpHeaders.IF_MATCH, "\"7\""))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.currentVersion").value(0));
    mockMvc
        .perform(
            withJson(as(ADMIN, put("/api/v1/flights/" + id)), body)
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.ETAG, "\"1\""))
        .andExpect(jsonPath("$.schedDeparture").value("2027-01-20T02:00:00Z"));

    Map<String, Object> audit = assertSingleAudit(before, "FLIGHT_UPDATED", id);
    assertThat((String) audit.get("before_json")).contains("2027-01-20T01:00:00Z");
    assertThat((String) audit.get("after_json")).contains("2027-01-20T02:00:00Z");
  }

  /** PRD 13.4: moving a flight of a pairing moves the pairing span and its assignments' copy. */
  @Test
  void updateOfAPairedFlightMovesPairingAndAssignmentSpans() throws Exception {
    UUID pairing = createPairing("ZP-1", roundTripLegs("A", 20));
    MvcResult assigned = assign(pairing, "AD-1005", "CAPTAIN", 1);
    UUID assignment = UUID.fromString(read(assigned, "$.id"));
    UUID back = flightId("ZXA2");
    Set<UUID> before = auditIds();

    Map<String, Object> later =
        flightBody("ZXA2", "SUB", "CGK", "2027-01-20T04:00:00Z", "2027-01-20T05:30:00Z");
    later.remove("periodId");
    mockMvc
        .perform(
            withJson(as(SCHEDULER, put("/api/v1/flights/" + back)), later)
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.pairingId").value(pairing.toString()));

    Instant end = Instant.parse("2027-01-20T05:30:00Z");
    assertThat(
            jdbc.queryForObject(
                "select span_end from pairings where id = ?", java.sql.Timestamp.class, pairing))
        .isEqualTo(java.sql.Timestamp.from(end));
    assertThat(
            jdbc.queryForObject(
                "select span_end from assignments where id = ?",
                java.sql.Timestamp.class,
                assignment))
        .isEqualTo(java.sql.Timestamp.from(end));
    assertSingleAudit(before, "FLIGHT_UPDATED", back);
  }

  /** A flight change that breaks the pairing's leg rules is refused as a whole. */
  @Test
  void updateThatBreaksThePairingIsRejected() throws Exception {
    UUID pairing = createPairing("ZP-1", roundTripLegs("A", 20));
    UUID back = flightId("ZXA2");
    Set<UUID> before = auditIds();

    // Departs 10 minutes after the outbound arrives: below min-turnaround (rule 4).
    Map<String, Object> tooSoon =
        flightBody("ZXA2", "SUB", "CGK", "2027-01-20T02:40:00Z", "2027-01-20T04:10:00Z");
    tooSoon.remove("periodId");
    mockMvc
        .perform(
            withJson(as(SCHEDULER, put("/api/v1/flights/" + back)), tooSoon)
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("PAIRING_INVALID"))
        .andExpect(jsonPath("$.details[0].field").value("legs[1]"));
    assertThat(versionOf("flights", back)).isZero();
    assertThat(versionOf("pairings", pairing)).isZero();
    assertNoNewAudit(before);
  }

  @Test
  void deleteOnlyWhenOutsideEveryPairing() throws Exception {
    UUID loose = createFlight("ZX1", "CGK", "SUB", "2027-01-20T01:00:00Z", "2027-01-20T02:30:00Z");
    UUID paired = flightId("AD101");
    Set<UUID> before = auditIds();

    mockMvc
        .perform(
            as(ADMIN, delete("/api/v1/flights/" + paired)).header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    mockMvc
        .perform(
            as(ADMIN, delete("/api/v1/flights/" + loose)).header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isNoContent());
    mockMvc.perform(as(ADMIN, get("/api/v1/flights/" + loose))).andExpect(status().isNotFound());
    assertThat(assertSingleAudit(before, "FLIGHT_DELETED", loose))
        .containsEntry("after_json", null);
  }

  private void expectInvalid(Map<String, Object> body, String field) throws Exception {
    mockMvc
        .perform(withJson(as(SCHEDULER, post("/api/v1/flights")), body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.details[0].field").value(field));
  }
}
