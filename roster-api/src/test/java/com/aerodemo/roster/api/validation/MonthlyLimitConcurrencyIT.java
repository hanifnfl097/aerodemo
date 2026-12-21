package com.aerodemo.roster.api.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.aerodemo.roster.api.support.RosterFixtures;
import com.aerodemo.roster.persistence.demo.DemoDataSeeder;
import com.aerodemo.roster.persistence.rules.RuleSettings;
import com.aerodemo.roster.rules.RuleEngine;
import com.aerodemo.roster.rules.testing.TestRules;
import com.aerodemo.roster.rules.testing.Wib;
import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * PRD 15.1 with an hour rule: two assignments that are each valid but together exceed the monthly
 * limit, sent at the same moment. The per-crew lock makes the second request validate against the
 * first, so exactly one wins. The limit is lowered for this context only so two short pairings
 * reach it (ADR 0002); production keeps the PRD 10 value.
 */
@TestPropertySource(properties = "roster.rules.flight-time.max-calendar-month=PT5H")
class MonthlyLimitConcurrencyIT extends RosterFixtures {

  /** The seed is designed for the PRD 10 limits, so it is checked with those. */
  @Override
  protected void seedDemoData(DemoDataSeeder seeder) {
    seeder.seed(new RuleSettings(TestRules.defaults(), Wib.ZONE, RuleEngine.standard()));
  }

  @Test
  void twoAssignmentsThatTogetherExceedTheMonthlyLimit() throws Exception {
    // Two 3-hour round trips on 20 and 21 January: 6 hours against a 5-hour month.
    UUID first = createPairing("ZP-1", roundTripLegs("A", 20));
    UUID second = createPairing("ZP-2", roundTripLegs("B", 21));
    UUID crew = crewId("AD-1002");

    List<MvcResult> results =
        race(
            withJson(
                as(SCHEDULER, post("/api/v1/assignments")),
                assignmentBody(first, crew, "CAPTAIN", 1)),
            withJson(
                as(SCHEDULER, post("/api/v1/assignments")),
                assignmentBody(second, crew, "CAPTAIN", 1)));

    assertThat(results.stream().map(r -> r.getResponse().getStatus()))
        .containsExactlyInAnyOrder(201, 422);
    String loser =
        body(
            results.stream()
                .filter(r -> r.getResponse().getStatus() == 422)
                .findFirst()
                .orElseThrow());
    assertThat((String) JsonPath.read(loser, "$.code")).isEqualTo("ASSIGNMENT_REJECTED");
    assertThat(JsonPath.<List<String>>read(loser, "$.violations[*].code"))
        .contains("FLIGHT_TIME_MONTH_EXCEEDED");
    assertThat(
            jdbc.queryForObject(
                "select count(*) from assignments where crew_member_id = ?", Integer.class, crew))
        .isEqualTo(1);
  }

  private List<MvcResult> race(MockHttpServletRequestBuilder... requests) throws Exception {
    CountDownLatch start = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(requests.length);
    try {
      List<Future<MvcResult>> futures = new ArrayList<>();
      for (var request : requests) {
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
}
