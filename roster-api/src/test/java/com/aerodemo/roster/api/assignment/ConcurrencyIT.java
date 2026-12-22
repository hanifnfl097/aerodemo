package com.aerodemo.roster.api.assignment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.aerodemo.roster.api.support.RosterFixtures;
import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * PRD 15.1 scenarios that do not depend on hour rules: two schedulers act at the same moment and
 * exactly one wins, the other gets a precise error instead of a 500.
 */
class ConcurrencyIT extends RosterFixtures {

  /** Runs both requests at once and returns their results in order. */
  private List<MvcResult> race(MockHttpServletRequestBuilder a, MockHttpServletRequestBuilder b)
      throws Exception {
    CountDownLatch start = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      List<Future<MvcResult>> futures = new ArrayList<>();
      for (MockHttpServletRequestBuilder request : List.of(a, b)) {
        futures.add(
            pool.submit(
                () -> {
                  start.await();
                  return mockMvc.perform(request).andReturn();
                }));
      }
      start.countDown();
      List<MvcResult> results = new ArrayList<>();
      for (Future<MvcResult> future : futures) {
        results.add(future.get());
      }
      return results;
    } finally {
      pool.shutdownNow();
    }
  }

  private static List<Integer> statuses(List<MvcResult> results) {
    return results.stream().map(r -> r.getResponse().getStatus()).toList();
  }

  private static MvcResult withStatus(List<MvcResult> results, int status) {
    return results.stream()
        .filter(r -> r.getResponse().getStatus() == status)
        .findFirst()
        .orElseThrow();
  }

  private MockHttpServletRequestBuilder create(Map<String, Object> body) {
    return withJson(as(SCHEDULER, post("/api/v1/assignments")), body);
  }

  @Test
  void sameCrewOnTwoOverlappingPairings() throws Exception {
    UUID crew = crewId("AD-1001");
    List<MvcResult> results =
        race(
            create(assignmentBody(pairingId("P2701-T6-A"), crew, "CAPTAIN", 1)),
            create(assignmentBody(pairingId("P2701-T6-B"), crew, "CAPTAIN", 1)));

    assertThat(statuses(results)).containsExactlyInAnyOrder(201, 422);
    String error = body(withStatus(results, 422));
    assertThat((String) JsonPath.read(error, "$.code")).isEqualTo("ASSIGNMENT_REJECTED");
    assertThat((String) JsonPath.read(error, "$.violations[0].code"))
        .isEqualTo("ASSIGNMENT_OVERLAP");
    assertThat(
            jdbc.queryForObject(
                "select count(*) from assignments where crew_member_id = ?", Integer.class, crew))
        .isEqualTo(1);
    assertThat(auditIds()).hasSize(1);
  }

  @Test
  void twoCrewForTheSameSlot() throws Exception {
    UUID pairing = pairingId("P2701-T1-1");
    List<MvcResult> results =
        race(
            create(assignmentBody(pairing, crewId("AD-1003"), "CAPTAIN", 1)),
            create(assignmentBody(pairing, crewId("AD-1004"), "CAPTAIN", 1)));

    assertThat(statuses(results)).containsExactlyInAnyOrder(201, 409);
    assertThat((String) JsonPath.read(body(withStatus(results, 409)), "$.code"))
        .isEqualTo("DUPLICATE_RESOURCE");
    assertThat(jdbc.queryForObject("select count(*) from assignments", Integer.class)).isEqualTo(1);
  }

  @Test
  void twoUpdatesWithTheSameIfMatch() throws Exception {
    UUID id =
        UUID.fromString(read(assign(pairingId("P2701-T1-1"), "AD-1003", "CAPTAIN", 1), "$.id"));
    List<MvcResult> results =
        race(
            withJson(
                    as(SCHEDULER, put("/api/v1/assignments/" + id)),
                    Map.of("crewMemberId", crewId("AD-1004")))
                .header(HttpHeaders.IF_MATCH, "\"0\""),
            withJson(
                    as(SCHEDULER, put("/api/v1/assignments/" + id)),
                    Map.of("crewMemberId", crewId("AD-1005")))
                .header(HttpHeaders.IF_MATCH, "\"0\""));

    assertThat(statuses(results)).containsExactlyInAnyOrder(200, 409);
    assertThat((String) JsonPath.read(body(withStatus(results, 409)), "$.code"))
        .isEqualTo("VERSION_CONFLICT");
    assertThat(versionOf("assignments", id)).isEqualTo(1);
  }

  /**
   * PRD 15.1 last row: a swap approval and an assignment change for the same crew member. Both lock
   * the crew row, so one waits and then validates on the state the other left.
   */
  @Test
  void swapApprovalRacesAnAssignmentChange() throws Exception {
    UUID offered =
        UUID.fromString(read(assign(pairingId("P2701-T6-A"), "AD-1003", "CAPTAIN", 1), "$.id"));
    setPeriodStatus("PUBLISHED");
    UUID swap =
        UUID.fromString(
            read(
                mockMvc
                    .perform(
                        withJson(
                            as(CREW, post("/api/v1/swap-requests")),
                            Map.of(
                                "requesterAssignmentId",
                                offered,
                                "targetCrewMemberId",
                                crewId("AD-1001"))))
                    .andReturn(),
                "$.id"));
    mockMvc.perform(
        as("ad-1001", post("/api/v1/swap-requests/" + swap + "/accept"))
            .header(HttpHeaders.IF_MATCH, "\"0\""));
    Map<String, Object> overlapping =
        assignmentBody(pairingId("P2701-T6-B"), crewId("AD-1001"), "CAPTAIN", 1);
    overlapping.put("changeReason", "Kru pengganti mendadak");

    List<MvcResult> results =
        race(
            as(SCHEDULER, post("/api/v1/swap-requests/" + swap + "/approve"))
                .header(HttpHeaders.IF_MATCH, "\"1\""),
            withJson(as("scheduler2", post("/api/v1/assignments")), overlapping));

    List<Integer> statuses = statuses(results);
    assertThat(statuses).containsAnyOf(200, 201).contains(422);
    MvcResult loser = withStatus(results, 422);
    String code = JsonPath.read(body(loser), "$.code");
    if (statuses.get(0) == 200) {
      assertThat(code).isEqualTo("ASSIGNMENT_REJECTED");
    } else {
      assertThat(code).isEqualTo("SWAP_ILLEGAL");
    }
    // Never both: AD-1001 flies at most one of the overlapping T6 pairings.
    assertThat(
            jdbc.queryForObject(
                "select count(*) from assignments where crew_member_id = ?",
                Integer.class,
                crewId("AD-1001")))
        .isEqualTo(1);
  }
}
