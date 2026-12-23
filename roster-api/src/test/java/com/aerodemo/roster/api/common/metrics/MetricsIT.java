package com.aerodemo.roster.api.common.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.job.ScheduledJobs;
import com.aerodemo.roster.api.support.RosterFixtures;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;

/** PRD 21.1: the API's metrics and who may read {@code /actuator/prometheus}. */
class MetricsIT extends RosterFixtures {

  @Autowired MeterRegistry registry;
  @Autowired ScheduledJobs jobs;

  private double counter(String name, String... tags) {
    Counter counter = registry.find(name).tags(tags).counter();
    return counter == null ? 0 : counter.count();
  }

  private double counterSum(String name) {
    return registry.find(name).counters().stream().mapToDouble(Counter::count).sum();
  }

  private long timerCount(String name, String... tags) {
    Timer timer = registry.find(name).tags(tags).timer();
    return timer == null ? 0 : timer.count();
  }

  @Test
  void validationsAreTimedAndTheirViolationsCounted() throws Exception {
    long crewRuns = timerCount("roster.validation.duration", "scope", "crew");
    long periodRuns = timerCount("roster.validation.duration", "scope", "period");
    double violations = counterSum("roster.violations");

    mockMvc
        .perform(
            withJson(
                as(SCHEDULER, post("/api/v1/assignments/validate")),
                assignmentBody(pairingId("P2701-T1-1"), crewId("AD-1004"), "CAPTAIN", 1)))
        .andExpect(status().isOk());
    String body =
        body(
            mockMvc
                .perform(as(SCHEDULER, get("/api/v1/roster-periods/" + periodId() + "/violations")))
                .andExpect(status().isOk())
                .andReturn());

    assertThat(timerCount("roster.validation.duration", "scope", "crew")).isEqualTo(crewRuns + 1);
    assertThat(timerCount("roster.validation.duration", "scope", "period"))
        .isEqualTo(periodRuns + 1);
    List<String> codes = com.jayway.jsonpath.JsonPath.read(body, "$.violations[*].code");
    List<String> severities = com.jayway.jsonpath.JsonPath.read(body, "$.violations[*].severity");
    assertThat(codes).isNotEmpty();
    // The dry run adds its own findings on top of the period's.
    assertThat(counterSum("roster.violations")).isGreaterThanOrEqualTo(violations + codes.size());
    assertThat(
            counter(
                "roster.violations", "code", codes.getFirst(), "severity", severities.getFirst()))
        .isPositive();
  }

  @Test
  void createdAssignmentsAreCountedBySource() throws Exception {
    double manual = counter("roster.assignments.created", "source", "MANUAL");
    UUID pairing = createPairing("P2701-M1", roundTripLegs("M1", 20));

    assign(pairing, "AD-1002", "CAPTAIN", 1);
    // A refused request creates nothing.
    mockMvc
        .perform(
            withJson(
                as(SCHEDULER, post("/api/v1/assignments")),
                assignmentBody(pairing, crewId("AD-1002"), "CAPTAIN", 1)))
        .andExpect(status().is4xxClientError());

    assertThat(counter("roster.assignments.created", "source", "MANUAL")).isEqualTo(manual + 1);
  }

  @Test
  void versionConflictsAreCounted() throws Exception {
    double conflicts = counter("roster.api.conflicts", "type", "version");
    UUID id =
        UUID.fromString(
            read(
                assign(createPairing("P2701-M2", roundTripLegs("M2", 21)), "AD-1002", "CAPTAIN", 1),
                "$.id"));

    mockMvc
        .perform(
            withJson(
                    as(SCHEDULER, put("/api/v1/assignments/" + id)),
                    Map.of("crewMemberId", crewId("AD-1004")))
                .header(HttpHeaders.IF_MATCH, "\"7\""))
        .andExpect(status().isConflict());

    assertThat(counter("roster.api.conflicts", "type", "version")).isEqualTo(conflicts + 1);
  }

  @Test
  void jobRunsAreCountedByOutcome() {
    double done = counter("roster.jobs.executed", "job", "idempotency-cleanup", "outcome", "done");

    jobs.cleanIdempotencyKeys();

    assertThat(counter("roster.jobs.executed", "job", "idempotency-cleanup", "outcome", "done"))
        .isEqualTo(done + 1);
  }

  @Test
  void onlyAdminsReadThePrometheusEndpoint() throws Exception {
    // Make sure every API metric has at least one series.
    jobs.cleanIdempotencyKeys();
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/roster-periods/" + periodId() + "/violations")))
        .andExpect(status().isOk());

    String text =
        body(
            mockMvc
                .perform(as(ADMIN, get("/actuator/prometheus")))
                .andExpect(status().isOk())
                .andReturn());
    assertThat(text)
        .contains("roster_validation_duration_seconds_count{")
        .contains("roster_violations_total{")
        .contains("roster_jobs_executed_total{");

    mockMvc.perform(as(SCHEDULER, get("/actuator/prometheus"))).andExpect(status().isForbidden());
    mockMvc.perform(as(CREW, get("/actuator/prometheus"))).andExpect(status().isForbidden());
    mockMvc.perform(get("/actuator/prometheus")).andExpect(status().isUnauthorized());
  }
}
