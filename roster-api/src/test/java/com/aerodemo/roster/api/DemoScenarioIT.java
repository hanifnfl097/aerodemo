package com.aerodemo.roster.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.AbstractApiIT;
import com.aerodemo.roster.persistence.solver.SolverRunStatus;
import com.aerodemo.roster.persistence.solver.SolverRunStore;
import com.aerodemo.roster.persistence.solver.SolverRunStore.NewSuggestion;
import com.aerodemo.roster.rules.Position;
import com.jayway.jsonpath.JsonPath;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * The demo scenario of PRD 3, end to end over HTTP on a new period 2027-02: the scheduler logs in,
 * creates the period, a flight pair and a pairing, assigns crew, sees a violation with its
 * explanation, fixes it, asks the solver for the rest, accepts and publishes; then a crew member
 * logs in and sees the duty and the remaining flight time limits.
 *
 * <p>The api module does not carry OR-Tools, so the worker's part is played through {@link
 * SolverRunStore} as in {@code SolverRunIT}; the real solver runs in {@code SeedSolverIT} and in
 * the compose walk-through (ADR 0002).
 */
class DemoScenarioIT extends AbstractApiIT {

  private static final String PAIRING = "P2702-001";

  @Autowired SolverRunStore store;

  private String scheduler;

  /** A request with the scheduler's own token, obtained by the login of step 1. */
  private MockHttpServletRequestBuilder asScheduler(MockHttpServletRequestBuilder request) {
    return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + scheduler);
  }

  private MvcResult send(MockHttpServletRequestBuilder request, Object body, int status)
      throws Exception {
    return mockMvc
        .perform(withJson(asScheduler(request), body))
        .andExpect(status().is(status))
        .andReturn();
  }

  private UUID flight(UUID period, String no, String from, String to, String dep, String arr)
      throws Exception {
    Map<String, Object> body = new HashMap<>();
    body.put("periodId", period);
    body.put("flightNo", no);
    body.put("originId", airportId(from));
    body.put("destinationId", airportId(to));
    body.put("schedDeparture", dep);
    body.put("schedArrival", arr);
    body.put("aircraftTypeId", aircraftTypeId("A320"));
    return UUID.fromString(read(send(post("/api/v1/flights"), body, 201), "$.id"));
  }

  private Map<String, Object> assignment(UUID pairing, String employeeNo, String position) {
    return Map.of(
        "pairingId",
        pairing,
        "crewMemberId",
        crewId(employeeNo),
        "position",
        position,
        "slotNo",
        1);
  }

  @Test
  void schedulerBuildsAndPublishesARosterThatTheCrewThenSees() throws Exception {
    // 1. The scheduler logs in.
    scheduler = loginJson(SCHEDULER, DEMO_PASSWORD).read("$.accessToken");

    // 2. A new roster period.
    UUID period =
        UUID.fromString(
            read(
                send(
                    post("/api/v1/roster-periods"),
                    Map.of("name", "2027-02", "startDate", "2027-02-01", "endDate", "2027-02-28"),
                    201),
                "$.id"));

    // 3. Flights and a day-trip pairing CGK-SUB-CGK on 10 February, 08:00 to 11:45 WIB.
    UUID out =
        flight(period, "AD901", "CGK", "SUB", "2027-02-10T01:00:00Z", "2027-02-10T02:30:00Z");
    UUID back =
        flight(period, "AD902", "SUB", "CGK", "2027-02-10T03:15:00Z", "2027-02-10T04:45:00Z");
    Map<String, Object> pairingBody = new HashMap<>();
    pairingBody.put("periodId", period);
    pairingBody.put("code", PAIRING);
    pairingBody.put("baseAirportId", airportId("CGK"));
    pairingBody.put("aircraftTypeId", aircraftTypeId("A320"));
    pairingBody.put(
        "legs",
        List.of(
            Map.of("flightId", out, "dutyNo", 1, "legNo", 1),
            Map.of("flightId", back, "dutyNo", 1, "legNo", 2)));
    UUID pairing = UUID.fromString(read(send(post("/api/v1/pairings"), pairingBody, 201), "$.id"));

    // 4. A captain by hand.
    send(post("/api/v1/assignments"), assignment(pairing, "AD-1001", "CAPTAIN"), 201);

    // 5. The first officer of choice fails: the dry run explains why (T3, medical ended 20 Jan).
    String dryRun =
        body(
            send(
                post("/api/v1/assignments/validate"),
                assignment(pairing, "AD-1007", "FIRST_OFFICER"),
                200));
    assertThat(JsonPath.<Boolean>read(dryRun, "$.allowed")).isFalse();
    assertThat(JsonPath.<List<String>>read(dryRun, "$.violations[*].code"))
        .contains("CREDENTIAL_EXPIRED");
    assertThat(JsonPath.<List<String>>read(dryRun, "$.violations[*].message"))
        .anySatisfy(message -> assertThat(message).contains("AD-1007"));
    send(post("/api/v1/assignments"), assignment(pairing, "AD-1007", "FIRST_OFFICER"), 422);

    // 6. Fixed with another first officer.
    send(post("/api/v1/assignments"), assignment(pairing, "AD-1010", "FIRST_OFFICER"), 201);

    // 7. The solver proposes the cabin crew; the worker's part is played here.
    UUID run =
        UUID.fromString(
            read(
                send(post("/api/v1/roster-periods/" + period + "/solver-runs"), Map.of(), 202),
                "$.id"));
    assertThat(store.claimNext("demo-worker", clock.instant())).isPresent();
    List<NewSuggestion> suggestions =
        List.of(
            new NewSuggestion(pairing, crewId("AD-1015"), Position.PURSER, 1),
            new NewSuggestion(pairing, crewId("AD-1017"), Position.FLIGHT_ATTENDANT, 1),
            new NewSuggestion(pairing, crewId("AD-1040"), Position.FLIGHT_ATTENDANT, 2),
            new NewSuggestion(pairing, crewId("AD-1041"), Position.FLIGHT_ATTENDANT, 3));
    assertThat(
            store.finish(
                run,
                SolverRunStatus.SUCCEEDED,
                """
                {"status":"OPTIMAL","optimal":true,"objective":0.0,"bestBound":0.0,
                 "wallTimeMs":40,"numVariables":40,"numConstraints":60,"unfilledSlots":0,
                 "suggestions":4,"droppedSuggestions":0,"unfillablePairings":[]}
                """,
                null,
                clock.instant(),
                suggestions))
        .isTrue();
    mockMvc
        .perform(asScheduler(get("/api/v1/solver-runs/" + run)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("SUCCEEDED"));
    String accepted =
        body(send(post("/api/v1/solver-runs/" + run + "/accept"), Map.of("mode", "ALL"), 200));
    assertThat(JsonPath.<List<Object>>read(accepted, "$.created")).hasSize(4);
    assertThat(JsonPath.<List<Object>>read(accepted, "$.rejected")).isEmpty();

    // 8. No errors left; publish.
    mockMvc
        .perform(asScheduler(get("/api/v1/roster-periods/" + period + "/violations")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.errors").value(0));
    MvcResult current =
        mockMvc
            .perform(asScheduler(get("/api/v1/roster-periods/" + period)))
            .andExpect(status().isOk())
            .andReturn();
    mockMvc
        .perform(
            asScheduler(post("/api/v1/roster-periods/" + period + "/publish"))
                .header(HttpHeaders.IF_MATCH, current.getResponse().getHeader(HttpHeaders.ETAG)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("PUBLISHED"));

    // 9. The first officer logs in and sees the duty and what is left of the limits.
    String crew = loginJson("ad-1010", DEMO_PASSWORD).read("$.accessToken");
    String schedule =
        body(
            mockMvc
                .perform(
                    get("/api/v1/me/schedule?from=2027-02-01&to=2027-02-28")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + crew))
                .andExpect(status().isOk())
                .andReturn());
    assertThat(JsonPath.<List<String>>read(schedule, "$.items[*].pairingCode"))
        .containsExactly(PAIRING);
    String limits =
        body(
            mockMvc
                .perform(
                    get("/api/v1/me/limits").header(HttpHeaders.AUTHORIZATION, "Bearer " + crew))
                .andExpect(status().isOk())
                .andReturn());
    assertThat(JsonPath.<List<Object>>read(limits, "$.limits")).isNotEmpty();
  }
}
