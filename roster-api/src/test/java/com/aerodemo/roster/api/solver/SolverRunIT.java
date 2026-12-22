package com.aerodemo.roster.api.solver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.RosterFixtures;
import com.aerodemo.roster.persistence.solver.SolverRunStatus;
import com.aerodemo.roster.persistence.solver.SolverRunStore;
import com.aerodemo.roster.persistence.solver.SolverRunStore.NewSuggestion;
import com.aerodemo.roster.rules.Position;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

/**
 * PRD 13.10 through the API. The worker is not part of this module: a run's outcome is written the
 * way the worker writes it, through {@link SolverRunStore}.
 */
class SolverRunIT extends RosterFixtures {

  private static final String STATS =
      """
      {"status":"OPTIMAL","optimal":true,"objective":0.0,"bestBound":0.0,"wallTimeMs":12,
       "numVariables":10,"numConstraints":20,"unfilledSlots":0,"suggestions":%d,
       "droppedSuggestions":0,"unfillablePairings":[]}
      """;

  @Autowired SolverRunStore store;

  private String runsPath() {
    return "/api/v1/roster-periods/" + periodId() + "/solver-runs";
  }

  private UUID requestRun(Map<String, Object> body) throws Exception {
    MvcResult result =
        mockMvc
            .perform(withJson(as(SCHEDULER, post(runsPath())), body))
            .andExpect(status().isAccepted())
            .andReturn();
    return UUID.fromString(read(result, "$.id"));
  }

  /** Plays the worker: takes the queued run and stores these suggestions as SUCCEEDED. */
  private void finish(UUID runId, List<NewSuggestion> suggestions) {
    assertThat(store.claimNext("test-worker", clock.instant()))
        .hasValueSatisfying(run -> assertThat(run.id()).isEqualTo(runId));
    assertThat(
            store.finish(
                runId,
                SolverRunStatus.SUCCEEDED,
                STATS.formatted(suggestions.size()),
                null,
                clock.instant(),
                suggestions))
        .isTrue();
  }

  private NewSuggestion suggestion(String pairing, String employeeNo, Position position, int slot) {
    return new NewSuggestion(pairingId(pairing), crewId(employeeNo), position, slot);
  }

  private MvcResult accept(UUID runId, Map<String, Object> body) throws Exception {
    return mockMvc
        .perform(withJson(as(SCHEDULER, post("/api/v1/solver-runs/" + runId + "/accept")), body))
        .andExpect(status().isOk())
        .andReturn();
  }

  @Test
  void emptyBodyQueuesARunWithTheDefaults() throws Exception {
    Set<UUID> before = auditIds();

    MvcResult result =
        mockMvc
            .perform(as(SCHEDULER, post(runsPath())))
            .andExpect(status().isAccepted())
            .andExpect(jsonPath("$.status").value("QUEUED"))
            .andExpect(jsonPath("$.rosterPeriodId").value(periodId().toString()))
            .andExpect(jsonPath("$.params.timeLimitSeconds").value(60))
            .andExpect(jsonPath("$.params.lockExisting").value(true))
            .andExpect(jsonPath("$.params.weights.fairness").value(5))
            .andExpect(jsonPath("$.requestedBy").value(userId(SCHEDULER).toString()))
            .andExpect(jsonPath("$.stats").doesNotExist())
            .andExpect(jsonPath("$.suggestionCount").value(0))
            .andReturn();

    UUID id = UUID.fromString(read(result, "$.id"));
    assertThat(result.getResponse().getHeader(HttpHeaders.LOCATION))
        .isEqualTo("/api/v1/solver-runs/" + id);
    Map<String, Object> audit = assertSingleAudit(before, "SOLVER_RUN_REQUESTED", id);
    assertThat(audit).containsEntry("entity_type", "SOLVER_RUN");
    assertThat((String) audit.get("after_json")).contains("\"timeLimitSeconds\": 60");
  }

  @Test
  void givenParametersAreStored() throws Exception {
    UUID id =
        requestRun(
            Map.of(
                "timeLimitSeconds", 300, "lockExisting", false, "weights", Map.of("fairness", 0)));

    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/solver-runs/" + id)))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.ETAG, "\"0\""))
        .andExpect(jsonPath("$.params.timeLimitSeconds").value(300))
        .andExpect(jsonPath("$.params.lockExisting").value(false))
        .andExpect(jsonPath("$.params.weights.fairness").value(0));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"timeLimitSeconds\":0}",
        "{\"timeLimitSeconds\":301}",
        "{\"weights\":{\"fairness\":11}}",
        "{\"weights\":{\"fairness\":-1}}"
      })
  void parametersOutsideTheirRangeAreRejected(String body) throws Exception {
    mockMvc
        .perform(
            as(SCHEDULER, post(runsPath()))
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    assertThat(store.forPeriod(periodId())).isEmpty();
  }

  @Test
  void secondRunWhileOneIsActiveIsRejected() throws Exception {
    requestRun(Map.of());
    Set<UUID> before = auditIds();

    mockMvc
        .perform(withJson(as(SCHEDULER, post(runsPath())), Map.of()))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("SOLVER_RUN_ACTIVE"));
    assertNoNewAudit(before);
  }

  @Test
  void aFinishedRunAllowsTheNextOne() throws Exception {
    UUID first = requestRun(Map.of());
    finish(first, List.of());

    UUID second = requestRun(Map.of());

    mockMvc
        .perform(as(SCHEDULER, get(runsPath())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(2))
        .andExpect(jsonPath("$[0].id").value(second.toString()))
        .andExpect(jsonPath("$[1].id").value(first.toString()))
        .andExpect(jsonPath("$[1].status").value("SUCCEEDED"))
        .andExpect(jsonPath("$[1].stats.status").value("OPTIMAL"))
        .andExpect(jsonPath("$[1].stats.unfillablePairings.length()").value(0));
  }

  @ParameterizedTest
  @ValueSource(strings = {"PUBLISHED", "ARCHIVED"})
  void onlyADraftPeriodCanBeSolved(String status) throws Exception {
    setPeriodStatus(status);

    mockMvc
        .perform(withJson(as(SCHEDULER, post(runsPath())), Map.of()))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PERIOD_NOT_EDITABLE"));
  }

  @Test
  void unknownPeriodIsNotFound() throws Exception {
    String path = "/api/v1/roster-periods/" + UUID.randomUUID() + "/solver-runs";
    mockMvc.perform(withJson(as(SCHEDULER, post(path)), Map.of())).andExpect(status().isNotFound());
    mockMvc.perform(as(SCHEDULER, get(path))).andExpect(status().isNotFound());
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/solver-runs/" + UUID.randomUUID())))
        .andExpect(status().isNotFound());
  }

  @Test
  void theSameIdempotencyKeyReplaysTheRun() throws Exception {
    String key = UUID.randomUUID().toString();
    MvcResult first =
        mockMvc
            .perform(
                withJson(as(SCHEDULER, post(runsPath())), Map.of()).header("Idempotency-Key", key))
            .andExpect(status().isAccepted())
            .andReturn();

    mockMvc
        .perform(withJson(as(SCHEDULER, post(runsPath())), Map.of()).header("Idempotency-Key", key))
        .andExpect(status().isAccepted())
        .andExpect(header().string("Idempotent-Replayed", "true"))
        .andExpect(jsonPath("$.id").value((String) read(first, "$.id")));
    assertThat(store.forPeriod(periodId())).hasSize(1);
  }

  @ParameterizedTest
  @ValueSource(strings = {ADMIN, CREW})
  void onlyTheSchedulerUsesTheSolver(String user) throws Exception {
    mockMvc
        .perform(withJson(as(user, post(runsPath())), Map.of()))
        .andExpect(status().isForbidden());
    mockMvc.perform(as(user, get(runsPath()))).andExpect(status().isForbidden());
  }

  @Test
  void cancelStopsAQueuedRunOnce() throws Exception {
    UUID id = requestRun(Map.of());
    Set<UUID> before = auditIds();

    mockMvc
        .perform(as(SCHEDULER, post("/api/v1/solver-runs/" + id + "/cancel")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("CANCELLED"))
        .andExpect(header().string(HttpHeaders.ETAG, "\"1\""));
    assertSingleAudit(before, "SOLVER_RUN_CANCELLED", id);

    mockMvc
        .perform(as(SCHEDULER, post("/api/v1/solver-runs/" + id + "/cancel")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("STATE_TRANSITION_INVALID"));
    // A cancelled run no longer blocks the period.
    requestRun(Map.of());
  }

  @Test
  void suggestionsCarryTheViolationsOfAllOfThemTogether() throws Exception {
    UUID id = requestRun(Map.of());
    // AD-1001 on both T6 pairings, which overlap: each alone is fine, together an ERROR.
    finish(
        id,
        List.of(
            suggestion("P2701-T6-A", "AD-1001", Position.CAPTAIN, 1),
            suggestion("P2701-T6-B", "AD-1001", Position.CAPTAIN, 1)));

    MvcResult result =
        mockMvc
            .perform(as(SCHEDULER, get("/api/v1/solver-runs/" + id + "/suggestions")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.suggestions.length()").value(2))
            .andExpect(jsonPath("$.suggestions[0].pairingCode").value("P2701-T6-A"))
            .andExpect(jsonPath("$.suggestions[0].position").value("CAPTAIN"))
            .andExpect(jsonPath("$.suggestions[0].slotNo").value(1))
            .andReturn();

    List<String> ids = read(result, "$.suggestions[*].id");
    List<String> overlapIds =
        read(result, "$.violations[?(@.code == 'ASSIGNMENT_OVERLAP')].assignmentIds[*]");
    assertThat(overlapIds).containsAll(ids);
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/solver-runs/" + id)))
        .andExpect(jsonPath("$.suggestionCount").value(2));
  }

  @Test
  void acceptAllStoresWhatStillFitsAndReportsTheRest() throws Exception {
    assign(pairingId("P2701-T1-2"), "AD-1003", "CAPTAIN", 1);
    UUID id = requestRun(Map.of());
    finish(
        id,
        List.of(
            suggestion("P2701-T1-1", "AD-1003", Position.CAPTAIN, 1),
            suggestion("P2701-T1-1", "AD-1007", Position.FIRST_OFFICER, 1),
            // Slot taken by the manual assignment above.
            suggestion("P2701-T1-2", "AD-1001", Position.CAPTAIN, 1),
            // AD-1003 already flies T1-2.
            suggestion("P2701-T1-2", "AD-1003", Position.CAPTAIN, 2),
            suggestion("P2701-T6-A", "AD-1001", Position.CAPTAIN, 1),
            // Overlaps the T6-A suggestion accepted just before.
            suggestion("P2701-T6-B", "AD-1001", Position.CAPTAIN, 1)));
    Set<UUID> before = auditIds();

    MvcResult result = accept(id, Map.of("mode", "ALL"));

    assertThat((List<?>) read(result, "$.created")).hasSize(3);
    assertThat((List<String>) read(result, "$.rejected[*].code"))
        .containsExactlyInAnyOrder("SLOT_TAKEN", "CREW_TAKEN", "RULE_ERROR");
    assertThat((List<?>) read(result, "$.rejected[?(@.code == 'RULE_ERROR')].violations[*]"))
        .isNotEmpty();
    assertThat((List<?>) read(result, "$.removedAssignmentIds")).isEmpty();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from assignments where source = 'SOLVER' and solver_run_id = ?",
                Integer.class,
                id))
        .isEqualTo(3);
    Map<String, Object> audit = assertSingleAudit(before, "SOLVER_RUN_ACCEPTED", id);
    assertThat((String) audit.get("after_json")).contains("createdAssignmentIds");

    // Accepting again is safe: everything stored is now taken, the overlap still an ERROR.
    MvcResult again = accept(id, Map.of("mode", "ALL"));
    assertThat((List<?>) read(again, "$.created")).isEmpty();
    assertThat((List<?>) read(again, "$.rejected")).hasSize(6);
  }

  /** PRD 13.5 blocks deleting a pairing only for assignments; suggestions go with the pairing. */
  @Test
  void aPairingWithSuggestionsButNoAssignmentsCanBeDeleted() throws Exception {
    UUID pairing = pairingId("P2701-T7-1");
    UUID id = requestRun(Map.of());
    finish(id, List.of(suggestion("P2701-T7-1", "AD-1001", Position.CAPTAIN, 1)));
    String etag =
        mockMvc
            .perform(as(SCHEDULER, get("/api/v1/pairings/" + pairing)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getHeader(HttpHeaders.ETAG);

    mockMvc
        .perform(
            as(SCHEDULER, delete("/api/v1/pairings/" + pairing)).header(HttpHeaders.IF_MATCH, etag))
        .andExpect(status().isNoContent());

    assertThat(
            jdbc.queryForObject(
                "select count(*) from solver_suggestions where solver_run_id = ?",
                Integer.class,
                id))
        .isZero();
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/solver-runs/" + id)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("SUCCEEDED"));
  }

  @Test
  void acceptSelectedStoresOnlyTheChosenSuggestions() throws Exception {
    UUID id = requestRun(Map.of());
    finish(
        id,
        List.of(
            suggestion("P2701-T1-1", "AD-1003", Position.CAPTAIN, 1),
            suggestion("P2701-T1-1", "AD-1007", Position.FIRST_OFFICER, 1)));
    List<String> ids =
        read(
            mockMvc
                .perform(as(SCHEDULER, get("/api/v1/solver-runs/" + id + "/suggestions")))
                .andReturn(),
            "$.suggestions[*].id");

    MvcResult result =
        accept(id, Map.of("mode", "SELECTED", "suggestionIds", List.of(ids.getFirst())));

    assertThat((List<String>) read(result, "$.created[*].suggestionId"))
        .containsExactly(ids.getFirst());
    assertThat(
            jdbc.queryForObject(
                "select count(*) from assignments where solver_run_id = ?", Integer.class, id))
        .isEqualTo(1);
  }

  @Test
  void acceptValidatesItsBody() throws Exception {
    UUID id = requestRun(Map.of());
    finish(id, List.of(suggestion("P2701-T1-1", "AD-1003", Position.CAPTAIN, 1)));
    String path = "/api/v1/solver-runs/" + id + "/accept";

    for (Map<String, Object> body :
        List.<Map<String, Object>>of(
            Map.of("mode", "SELECTED"),
            Map.of("mode", "SELECTED", "suggestionIds", List.of()),
            Map.of("mode", "SELECTED", "suggestionIds", List.of(UUID.randomUUID())),
            Map.of("mode", "ALL", "suggestionIds", List.of(UUID.randomUUID())),
            Map.of())) {
      mockMvc
          .perform(withJson(as(SCHEDULER, post(path)), body))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }
    assertThat(jdbc.queryForObject("select count(*) from assignments", Integer.class)).isZero();
  }

  @Test
  void onlyASucceededRunCanBeAccepted() throws Exception {
    UUID id = requestRun(Map.of());

    mockMvc
        .perform(
            withJson(
                as(SCHEDULER, post("/api/v1/solver-runs/" + id + "/accept")),
                Map.of("mode", "ALL")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("STATE_TRANSITION_INVALID"));
  }

  @Test
  void acceptNeedsADraftPeriod() throws Exception {
    UUID id = requestRun(Map.of());
    finish(id, List.of(suggestion("P2701-T1-1", "AD-1003", Position.CAPTAIN, 1)));
    setPeriodStatus("PUBLISHED");

    mockMvc
        .perform(
            withJson(
                as(SCHEDULER, post("/api/v1/solver-runs/" + id + "/accept")),
                Map.of("mode", "ALL")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PERIOD_NOT_EDITABLE"));
  }

  /**
   * PRD 17.2: without lockExisting the run replaces older SOLVER assignments, never MANUAL ones.
   */
  @Test
  void acceptingARunWithoutLockExistingReplacesOlderSolverAssignments() throws Exception {
    assign(pairingId("P2701-T1-2"), "AD-1003", "CAPTAIN", 1);
    UUID first = requestRun(Map.of());
    finish(first, List.of(suggestion("P2701-T1-1", "AD-1003", Position.CAPTAIN, 1)));
    UUID older =
        UUID.fromString(read(accept(first, Map.of("mode", "ALL")), "$.created[0].assignmentId"));

    UUID second = requestRun(Map.of("lockExisting", false));
    finish(second, List.of(suggestion("P2701-T1-1", "AD-1007", Position.FIRST_OFFICER, 1)));

    MvcResult result = accept(second, Map.of("mode", "ALL"));

    assertThat((List<String>) read(result, "$.removedAssignmentIds"))
        .containsExactly(older.toString());
    assertThat((List<?>) read(result, "$.created")).hasSize(1);
    assertThat(jdbc.queryForList("select source from assignments order by source", String.class))
        .containsExactly("MANUAL", "SOLVER");
  }
}
