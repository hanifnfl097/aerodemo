package com.aerodemo.roster.api.pairing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.RosterFixtures;
import com.aerodemo.roster.persistence.demo.DemoDataConstants;
import com.aerodemo.roster.rules.Position;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/** PRD 7.4 and 13.4: pairings, their leg rules, duties and candidates. */
class PairingIT extends RosterFixtures {

  @Test
  void listShowsSeededPairingsWithFillState() throws Exception {
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/pairings?periodId=" + periodId() + "&size=1")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.page.totalElements").value(59))
        .andExpect(jsonPath("$.content[0].requiredSlots").value(6))
        .andExpect(jsonPath("$.content[0].filledSlots").value(0));
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/pairings?unfilled=false")))
        .andExpect(jsonPath("$.page.totalElements").value(0));
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/pairings?unfilled=true")))
        .andExpect(jsonPath("$.page.totalElements").value(59));
    // 15 Jan, 08:00 to 14:00 WIB: T6-A and T6-B, plus any regular pairing in the window.
    mockMvc
        .perform(
            as(
                ADMIN,
                get("/api/v1/pairings?from=2027-01-15T01:00:00Z&to=2027-01-15T07:00:00Z&size=200")))
        .andExpect(jsonPath("$.content[?(@.code == 'P2701-T6-A')]").exists())
        .andExpect(jsonPath("$.content[?(@.code == 'P2701-T6-B')]").exists())
        .andExpect(jsonPath("$.content[?(@.code == 'P2701-T1-1')]").doesNotExist());
  }

  @Test
  void unfilledFollowsTheComplement() throws Exception {
    UUID pairing = pairingId("P2701-T5-1");
    String[][] crew = {
      {"AD-1002", "CAPTAIN", "1"},
      {"AD-1008", "FIRST_OFFICER", "1"},
      {"AD-1013", "PURSER", "1"},
      {"AD-1018", "FLIGHT_ATTENDANT", "1"},
      {"AD-1019", "FLIGHT_ATTENDANT", "2"},
      {"AD-1020", "FLIGHT_ATTENDANT", "3"}
    };
    for (String[] c : crew) {
      assign(pairing, c[0], c[1], Integer.parseInt(c[2]));
    }
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/pairings?unfilled=false")))
        .andExpect(jsonPath("$.page.totalElements").value(1))
        .andExpect(jsonPath("$.content[0].filledSlots").value(6));
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/pairings?unfilled=true")))
        .andExpect(jsonPath("$.page.totalElements").value(58));
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/pairings/" + pairing + "/candidates?position=CAPTAIN")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(0));
  }

  /** PRD 13.4: duties for cockpit and cabin with report and release from roster.duty. */
  @Test
  void detailCarriesLegsDutiesComplementAndAssignments() throws Exception {
    UUID pairing = pairingId("P2701-T1-1");
    assign(pairing, "AD-1003", "CAPTAIN", 1);

    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/pairings/" + pairing)))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.ETAG, "\"0\""))
        .andExpect(jsonPath("$.baseAirport").value("CGK"))
        .andExpect(jsonPath("$.aircraftTypeCode").value("A320"))
        .andExpect(jsonPath("$.legs.length()").value(2))
        .andExpect(jsonPath("$.legs[0].flight.origin").value("CGK"))
        .andExpect(jsonPath("$.legs[0].flight.destination").value("KNO"))
        .andExpect(jsonPath("$.legs[1].flight.schedArrival").value("2027-01-04T06:15:00Z"))
        // 07:00 WIB departure: cockpit reports 60 min before, cabin 75; release 30 after arrival.
        .andExpect(jsonPath("$.duties.cockpit[0].report").value("2027-01-03T23:00:00Z"))
        .andExpect(jsonPath("$.duties.cabin[0].report").value("2027-01-03T22:45:00Z"))
        .andExpect(jsonPath("$.duties.cockpit[0].release").value("2027-01-04T06:45:00Z"))
        .andExpect(jsonPath("$.duties.cockpit[0].fdpMinutes").value(465))
        .andExpect(jsonPath("$.duties.cockpit[0].flightMinutes").value(330))
        .andExpect(jsonPath("$.duties.cockpit[0].legNos.length()").value(2))
        .andExpect(jsonPath("$.complement.length()").value(4))
        .andExpect(jsonPath("$.assignments[0].employeeNo").value("AD-1003"));
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/pairings/" + UUID.randomUUID())))
        .andExpect(status().isNotFound());
  }

  @Test
  void threeDayPairingHasThreeDuties() throws Exception {
    String code =
        jdbc.queryForObject(
            """
            select p.code from pairings p join pairing_legs l on l.pairing_id = p.id
            group by p.code having count(distinct l.duty_no) = 3 order by p.code limit 1
            """,
            String.class);
    mockMvc
        .perform(as(ADMIN, get("/api/v1/pairings/" + pairingId(code))))
        .andExpect(jsonPath("$.duties.cockpit.length()").value(3))
        .andExpect(jsonPath("$.duties.cabin.length()").value(3))
        .andExpect(jsonPath("$.duties.cockpit[1].legNos.length()").value(2));
  }

  @Test
  void createValidPairingWithOneAuditRow() throws Exception {
    List<Map<String, Object>> legs = roundTripLegs("A", 20);
    Set<UUID> before = auditIds();

    MvcResult result =
        mockMvc
            .perform(withJson(as(ADMIN, post("/api/v1/pairings")), pairingBody("ZP-1", legs)))
            .andExpect(status().isCreated())
            .andExpect(header().string(HttpHeaders.ETAG, "\"0\""))
            .andExpect(jsonPath("$.spanStart").value("2027-01-20T01:00:00Z"))
            .andExpect(jsonPath("$.spanEnd").value("2027-01-20T04:45:00Z"))
            .andExpect(jsonPath("$.legs.length()").value(2))
            .andExpect(jsonPath("$.requiredSlots").value(6))
            .andReturn();
    UUID id = UUID.fromString(read(result, "$.id"));
    assertThat(assertSingleAudit(before, "PAIRING_CREATED", id))
        .containsEntry("entity_type", "PAIRING")
        .containsEntry("roster_period_id", periodId());
  }

  // ---- PRD 7.4 rules 1 to 6 ----

  @Test
  void rule1AirportChainMustConnect() throws Exception {
    UUID out = createFlight("ZX1", "CGK", "SUB", "2027-01-20T01:00:00Z", "2027-01-20T02:30:00Z");
    UUID back = createFlight("ZX2", "JOG", "CGK", "2027-01-20T03:15:00Z", "2027-01-20T04:30:00Z");
    expectPairingInvalid(List.of(leg(out, 1, 1), leg(back, 1, 2)))
        .andExpect(jsonPath("$.details.length()").value(1))
        .andExpect(jsonPath("$.details[0].field").value("legs[1]"))
        .andExpect(
            jsonPath("$.details[0].issue").value(org.hamcrest.Matchers.containsString("aturan 1")));
  }

  @Test
  void rule2FirstAndLastLegTouchTheBase() throws Exception {
    UUID out = createFlight("ZX1", "SUB", "CGK", "2027-01-20T01:00:00Z", "2027-01-20T02:30:00Z");
    UUID back = createFlight("ZX2", "CGK", "SUB", "2027-01-20T03:15:00Z", "2027-01-20T04:45:00Z");
    expectPairingInvalid(List.of(leg(out, 1, 1), leg(back, 1, 2)))
        .andExpect(jsonPath("$.details.length()").value(2))
        .andExpect(
            jsonPath("$.details[0].issue").value(org.hamcrest.Matchers.containsString("aturan 2")))
        .andExpect(
            jsonPath("$.details[1].issue").value(org.hamcrest.Matchers.containsString("aturan 2")));
  }

  @Test
  void rule3EveryLegFliesThePairingsAircraftType() throws Exception {
    MvcResult type =
        mockMvc
            .perform(
                withJson(
                    as(ADMIN, post("/api/v1/aircraft-types")),
                    Map.of("code", "Z738", "name", "Tipe Fiktif")))
            .andExpect(status().isCreated())
            .andReturn();
    UUID out = createFlight("ZX1", "CGK", "SUB", "2027-01-20T01:00:00Z", "2027-01-20T02:30:00Z");
    Map<String, Object> other =
        flightBody("ZX2", "SUB", "CGK", "2027-01-20T03:15:00Z", "2027-01-20T04:45:00Z");
    other.put("aircraftTypeId", read(type, "$.id"));
    UUID back =
        UUID.fromString(
            read(
                mockMvc
                    .perform(withJson(as(SCHEDULER, post("/api/v1/flights")), other))
                    .andExpect(status().isCreated())
                    .andReturn(),
                "$.id"));
    expectPairingInvalid(List.of(leg(out, 1, 1), leg(back, 1, 2)))
        .andExpect(
            jsonPath("$.details[0].issue").value(org.hamcrest.Matchers.containsString("aturan 3")));
  }

  @Test
  void rule4TurnaroundInsideADuty() throws Exception {
    UUID out = createFlight("ZX1", "CGK", "SUB", "2027-01-20T01:00:00Z", "2027-01-20T02:30:00Z");
    UUID back = createFlight("ZX2", "SUB", "CGK", "2027-01-20T02:45:00Z", "2027-01-20T04:15:00Z");
    expectPairingInvalid(List.of(leg(out, 1, 1), leg(back, 1, 2)))
        .andExpect(
            jsonPath("$.details[0].issue").value(org.hamcrest.Matchers.containsString("aturan 4")));
  }

  @Test
  void rule5GapBetweenDuties() throws Exception {
    UUID out = createFlight("ZX1", "CGK", "SUB", "2027-01-20T01:00:00Z", "2027-01-20T02:30:00Z");
    UUID back = createFlight("ZX2", "SUB", "CGK", "2027-01-20T10:00:00Z", "2027-01-20T11:30:00Z");
    expectPairingInvalid(List.of(leg(out, 1, 1), leg(back, 2, 2)))
        .andExpect(
            jsonPath("$.details[0].issue").value(org.hamcrest.Matchers.containsString("aturan 5")));
  }

  /** Rule 6: pairings change only while the period is DRAFT (PRD 13.4). */
  @Test
  void rule6OnlyInADraftPeriod() throws Exception {
    List<Map<String, Object>> legs = roundTripLegs("A", 20);
    UUID seeded = pairingId("P2701-T1-1");
    for (String status : new String[] {"PUBLISHED", "ARCHIVED"}) {
      setPeriodStatus(status);
      mockMvc
          .perform(withJson(as(SCHEDULER, post("/api/v1/pairings")), pairingBody("ZP-1", legs)))
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value("PERIOD_NOT_EDITABLE"));
      mockMvc
          .perform(
              withJson(
                      as(SCHEDULER, put("/api/v1/pairings/" + seeded + "/legs")),
                      Map.of("legs", legs))
                  .header(HttpHeaders.IF_MATCH, "\"0\""))
          .andExpect(jsonPath("$.code").value("PERIOD_NOT_EDITABLE"));
      mockMvc
          .perform(
              as(SCHEDULER, delete("/api/v1/pairings/" + seeded))
                  .header(HttpHeaders.IF_MATCH, "\"0\""))
          .andExpect(jsonPath("$.code").value("PERIOD_NOT_EDITABLE"));
    }
  }

  @Test
  void legNumbersAndFlightsAreChecked() throws Exception {
    List<Map<String, Object>> legs = roundTripLegs("A", 20);
    UUID out = (UUID) legs.get(0).get("flightId");
    UUID back = (UUID) legs.get(1).get("flightId");
    // Gap in leg numbers.
    expectPairingInvalid(List.of(leg(out, 1, 1), leg(back, 1, 3)));
    // Duty numbers start at 1.
    expectPairingInvalid(List.of(leg(out, 2, 1), leg(back, 2, 2)));
    // The same flight twice, an unknown flight.
    mockMvc
        .perform(
            withJson(
                as(SCHEDULER, post("/api/v1/pairings")),
                pairingBody(
                    "ZP-1", List.of(leg(out, 1, 1), leg(out, 1, 2), leg(UUID.randomUUID(), 1, 3)))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.details.length()").value(2));
    // A flight that already sits in a seeded pairing.
    mockMvc
        .perform(
            withJson(
                as(SCHEDULER, post("/api/v1/pairings")),
                pairingBody("ZP-1", List.of(leg(flightId("AD101"), 1, 1)))))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));
    // Duplicate code in the period.
    mockMvc
        .perform(withJson(as(SCHEDULER, post("/api/v1/pairings")), pairingBody("P2701-T1-1", legs)))
        .andExpect(status().isConflict());
    assertThat(jdbc.queryForObject("select count(*) from pairings", Integer.class)).isEqualTo(59);
  }

  @Test
  void replaceLegsMovesAssignmentsBumpsVersionAndAudits() throws Exception {
    UUID pairing = createPairing("ZP-1", roundTripLegs("A", 20));
    UUID assignment = UUID.fromString(read(assign(pairing, "AD-1005", "CAPTAIN", 1), "$.id"));
    List<Map<String, Object>> later = roundTripLegs("B", 21);
    Set<UUID> before = auditIds();

    mockMvc
        .perform(
            withJson(
                    as(SCHEDULER, put("/api/v1/pairings/" + pairing + "/legs")),
                    Map.of("legs", later))
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.ETAG, "\"1\""))
        .andExpect(jsonPath("$.spanStart").value("2027-01-21T01:00:00Z"))
        .andExpect(jsonPath("$.filledSlots").value(1));
    assertThat(
            jdbc.queryForObject(
                "select span_start from assignments where id = ?",
                java.sql.Timestamp.class,
                assignment))
        .isEqualTo(java.sql.Timestamp.from(java.time.Instant.parse("2027-01-21T01:00:00Z")));
    // The old flights are free again.
    mockMvc
        .perform(as(ADMIN, get("/api/v1/flights?unassigned=true")))
        .andExpect(jsonPath("$.page.totalElements").value(2));
    assertSingleAudit(before, "PAIRING_UPDATED", pairing);

    // Same legs again with the stale ETag.
    mockMvc
        .perform(
            withJson(
                    as(SCHEDULER, put("/api/v1/pairings/" + pairing + "/legs")),
                    Map.of("legs", later))
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
  }

  /** PRD 13.4: a leg change that makes an assigned crew member overlap is refused. */
  @Test
  void replaceLegsThatCreatesAnOverlapIsRejectedWithViolations() throws Exception {
    // AD-1001 holds T6-A (15 Jan 08:00-12:00 WIB).
    assign(pairingId("P2701-T6-A"), "AD-1001", "CAPTAIN", 1);
    UUID pairing = createPairing("ZP-1", roundTripLegs("A", 20));
    assign(pairing, "AD-1001", "CAPTAIN", 1);
    UUID out = createFlight("ZXC1", "CGK", "SUB", "2027-01-15T03:00:00Z", "2027-01-15T04:30:00Z");
    UUID back = createFlight("ZXC2", "SUB", "CGK", "2027-01-15T05:15:00Z", "2027-01-15T06:45:00Z");
    Set<UUID> before = auditIds();

    mockMvc
        .perform(
            withJson(
                    as(SCHEDULER, put("/api/v1/pairings/" + pairing + "/legs")),
                    Map.of("legs", List.of(leg(out, 1, 1), leg(back, 1, 2))))
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("PAIRING_INVALID"))
        .andExpect(jsonPath("$.violations[0].code").value("ASSIGNMENT_OVERLAP"))
        .andExpect(jsonPath("$.violations[0].crew.employeeNo").value("AD-1001"))
        .andExpect(
            jsonPath("$.violations[0].message")
                .value(org.hamcrest.Matchers.containsString("P2701-T6-A")));
    assertThat(versionOf("pairings", pairing)).isZero();
    assertNoNewAudit(before);
  }

  @Test
  void deleteOnlyWithoutAssignments() throws Exception {
    UUID pairing = createPairing("ZP-1", roundTripLegs("A", 20));
    UUID busy = pairingId("P2701-T1-1");
    assign(busy, "AD-1003", "CAPTAIN", 1);
    Set<UUID> before = auditIds();

    mockMvc
        .perform(
            as(ADMIN, delete("/api/v1/pairings/" + busy)).header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    mockMvc
        .perform(
            as(ADMIN, delete("/api/v1/pairings/" + pairing)).header(HttpHeaders.IF_MATCH, "\"3\""))
        .andExpect(status().isConflict());
    mockMvc
        .perform(
            as(ADMIN, delete("/api/v1/pairings/" + pairing)).header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isNoContent());
    assertSingleAudit(before, "PAIRING_DELETED", pairing);
    // Its flights stay, now outside any pairing.
    mockMvc
        .perform(as(ADMIN, get("/api/v1/flights?unassigned=true")))
        .andExpect(jsonPath("$.page.totalElements").value(2));
  }

  /**
   * On an empty roster every active first officer is eligible on 4 January; full positions list
   * none.
   */
  @Test
  void candidatesListActiveCrewOfThePositionNotOnThePairing() throws Exception {
    UUID pairing = pairingId("P2701-T1-1");
    assign(pairing, "AD-1003", "CAPTAIN", 1);
    mockMvc
        .perform(
            as(
                SCHEDULER,
                get("/api/v1/pairings/" + pairing + "/candidates?position=FIRST_OFFICER")))
        .andExpect(status().isOk())
        // PRD 19's six first officers plus the reserve ones (ADR 0002).
        .andExpect(
            jsonPath("$.length()")
                .value(
                    6
                        + (int)
                            DemoDataConstants.RESERVE_POSITIONS.stream()
                                .filter(p -> p == Position.FIRST_OFFICER)
                                .count()))
        .andExpect(jsonPath("$[0].employeeNo").value("AD-1007"))
        .andExpect(jsonPath("$[0].eligible").value(true))
        .andExpect(jsonPath("$[0].errorCount").value(0));
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/pairings/" + pairing + "/candidates?position=CAPTAIN")))
        .andExpect(jsonPath("$.length()").value(0));
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/pairings/" + pairing + "/candidates")))
        .andExpect(status().isBadRequest());
    mockMvc
        .perform(
            as(
                SCHEDULER,
                get("/api/v1/pairings/" + UUID.randomUUID() + "/candidates?position=PURSER")))
        .andExpect(status().isNotFound());
  }

  /**
   * v1.2.0 (ADR 0002 butir 84): with slotNo on a filled slot every candidate is judged as the
   * occupant's replacement, and the verdict matches PUT /assignments/{id} for the same crew.
   */
  @Test
  void candidatesForAFilledSlotJudgeTheReplacementLikeTheUpdate() throws Exception {
    UUID pairing = pairingId("P2701-T6-A");
    UUID occupied = UUID.fromString(read(assign(pairing, "AD-1003", "CAPTAIN", 1), "$.id"));
    // T6-B overlaps T6-A, so its captain cannot take T6-A as well.
    assign(pairingId("P2701-T6-B"), "AD-1004", "CAPTAIN", 1);

    MvcResult result =
        mockMvc
            .perform(
                as(
                    SCHEDULER,
                    get("/api/v1/pairings/" + pairing + "/candidates?position=CAPTAIN&slotNo=1")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(org.hamcrest.Matchers.greaterThan(1)))
            .andExpect(jsonPath("$[0].eligible").value(true))
            .andExpect(jsonPath("$[?(@.employeeNo == 'AD-1003')]").isEmpty())
            .andExpect(jsonPath("$[?(@.employeeNo == 'AD-1004')].eligible").value(false))
            .andExpect(
                jsonPath("$[?(@.employeeNo == 'AD-1004')].topViolation.code")
                    .value("ASSIGNMENT_OVERLAP"))
            .andReturn();
    String firstEligible = read(result, "$[0].employeeNo");

    mockMvc
        .perform(
            withJson(
                    as(SCHEDULER, put("/api/v1/assignments/" + occupied)),
                    Map.of("crewMemberId", crewId("AD-1004")))
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isUnprocessableContent())
        .andExpect(
            jsonPath("$.violations[*].code")
                .value(org.hamcrest.Matchers.hasItem("ASSIGNMENT_OVERLAP")));
    mockMvc
        .perform(
            withJson(
                    as(SCHEDULER, put("/api/v1/assignments/" + occupied)),
                    Map.of("crewMemberId", crewId(firstEligible)))
                .header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isOk());
  }

  /** Without slotNo a full position still lists none; slotNo outside 1..complement is rejected. */
  @Test
  void candidatesSlotNoIsOptionalAndBounded() throws Exception {
    UUID pairing = pairingId("P2701-T1-1");
    assign(pairing, "AD-1003", "CAPTAIN", 1);
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/pairings/" + pairing + "/candidates?position=CAPTAIN")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(0));
    // An empty slot named explicitly behaves like the first empty slot.
    mockMvc
        .perform(
            as(
                SCHEDULER,
                get("/api/v1/pairings/" + pairing + "/candidates?position=FIRST_OFFICER&slotNo=1")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].employeeNo").value("AD-1007"));
    for (String slot : List.of("0", "2")) {
      mockMvc
          .perform(
              as(
                  SCHEDULER,
                  get(
                      "/api/v1/pairings/"
                          + pairing
                          + "/candidates?position=CAPTAIN&slotNo="
                          + slot)))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
          .andExpect(jsonPath("$.details[0].field").value("slotNo"));
    }
  }

  private ResultActions expectPairingInvalid(List<Map<String, Object>> legs) throws Exception {
    return mockMvc
        .perform(withJson(as(SCHEDULER, post("/api/v1/pairings")), pairingBody("ZP-1", legs)))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("PAIRING_INVALID"));
  }
}
