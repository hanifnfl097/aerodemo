package com.aerodemo.roster.api.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Builds flights and pairings of period 2027-01 through the API, on days the seed leaves free of
 * scenario pairings. Times are UTC; WIB is UTC+7.
 *
 * <p>By default the initial assignments of the seed (PRD 19 stage 3) are removed before each test,
 * so tests of the assignment mechanics start from an empty roster; subclasses that test the seeded
 * state override {@link #keepSeededAssignments()}.
 */
public abstract class RosterFixtures extends AbstractApiIT {

  protected boolean keepSeededAssignments() {
    return false;
  }

  @BeforeEach
  void clearSeededAssignments() {
    if (!keepSeededAssignments()) {
      jdbc.update("delete from assignments");
    }
  }

  protected Map<String, Object> flightBody(
      String flightNo, String origin, String destination, String departure, String arrival) {
    Map<String, Object> body = new HashMap<>();
    body.put("periodId", periodId());
    body.put("flightNo", flightNo);
    body.put("originId", airportId(origin));
    body.put("destinationId", airportId(destination));
    body.put("schedDeparture", departure);
    body.put("schedArrival", arrival);
    body.put("aircraftTypeId", aircraftTypeId("A320"));
    return body;
  }

  protected UUID createFlight(
      String flightNo, String origin, String destination, String departure, String arrival)
      throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                withJson(
                    as(SCHEDULER, post("/api/v1/flights")),
                    flightBody(flightNo, origin, destination, departure, arrival)))
            .andExpect(status().isCreated())
            .andReturn();
    return UUID.fromString(read(result, "$.id"));
  }

  /** A leg as the request expects it. */
  protected static Map<String, Object> leg(UUID flightId, int dutyNo, int legNo) {
    return Map.of("flightId", flightId, "dutyNo", dutyNo, "legNo", legNo);
  }

  protected Map<String, Object> pairingBody(String code, List<Map<String, Object>> legs) {
    Map<String, Object> body = new HashMap<>();
    body.put("periodId", periodId());
    body.put("code", code);
    body.put("baseAirportId", airportId("CGK"));
    body.put("aircraftTypeId", aircraftTypeId("A320"));
    body.put("legs", new ArrayList<>(legs));
    return body;
  }

  /** CGK-SUB-CGK on the given day of January 2027, 08:00 and 10:15 WIB. */
  protected List<Map<String, Object>> roundTripLegs(String suffix, int day) throws Exception {
    String date = String.format("2027-01-%02d", day);
    UUID out =
        createFlight("ZX" + suffix + "1", "CGK", "SUB", date + "T01:00:00Z", date + "T02:30:00Z");
    UUID back =
        createFlight("ZX" + suffix + "2", "SUB", "CGK", date + "T03:15:00Z", date + "T04:45:00Z");
    return List.of(leg(out, 1, 1), leg(back, 1, 2));
  }

  protected UUID createPairing(String code, List<Map<String, Object>> legs) throws Exception {
    MvcResult result =
        mockMvc
            .perform(withJson(as(SCHEDULER, post("/api/v1/pairings")), pairingBody(code, legs)))
            .andExpect(status().isCreated())
            .andReturn();
    return UUID.fromString(read(result, "$.id"));
  }

  protected Map<String, Object> assignmentBody(
      UUID pairingId, UUID crewMemberId, String position, int slotNo) {
    Map<String, Object> body = new HashMap<>();
    body.put("pairingId", pairingId);
    body.put("crewMemberId", crewMemberId);
    body.put("position", position);
    body.put("slotNo", slotNo);
    return body;
  }

  protected MvcResult assign(UUID pairingId, String employeeNo, String position, int slotNo)
      throws Exception {
    return mockMvc
        .perform(
            withJson(
                as(SCHEDULER, post("/api/v1/assignments")),
                assignmentBody(pairingId, crewId(employeeNo), position, slotNo)))
        .andExpect(status().isCreated())
        .andReturn();
  }

  /**
   * Makes the seeded period publishable: every pairing whose complement is not full is cancelled,
   * so only fully staffed pairings stay active. Needs the seeded assignments.
   */
  protected void cancelUnfilledPairings() {
    jdbc.update(
        """
        update pairings p set status = 'CANCELLED'
        where p.roster_period_id = ?
          and (select count(*) from assignments a where a.pairing_id = p.id)
            < (select sum(c.required_count) from aircraft_type_complements c
               where c.aircraft_type_id = p.aircraft_type_id)
        """,
        periodId());
  }

  /** Notifications of a user as rows: type, title, body, payload and dedup key. */
  protected List<Map<String, Object>> notificationsOf(String username) {
    return jdbc.queryForList(
        "select type, title, body, payload::text as payload, dedup_key from notifications"
            + " where user_id = ? order by created_at, id",
        userId(username));
  }
}
