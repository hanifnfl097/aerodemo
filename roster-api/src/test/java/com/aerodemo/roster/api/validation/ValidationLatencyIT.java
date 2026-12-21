package com.aerodemo.roster.api.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.RosterFixtures;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * PRD 24 M3: the 95th percentile of a dry-run validation on the demo seed stays under 150 ms. The
 * request is the T1 action (the captain with the busiest week), timed end to end through MockMvc
 * after a warm-up; the measured value is logged for the README.
 */
class ValidationLatencyIT extends RosterFixtures {

  private static final Logger log = LoggerFactory.getLogger(ValidationLatencyIT.class);

  private static final int WARMUP = 20;
  private static final int RUNS = 100;
  private static final long LIMIT_MILLIS = 150;

  @Override
  protected boolean keepSeededAssignments() {
    return true;
  }

  @Test
  void p95OfADryRunIsUnder150Milliseconds() throws Exception {
    Map<String, Object> body =
        assignmentBody(pairingId("P2701-T1-6"), crewId("AD-1003"), "CAPTAIN", 1);
    for (int i = 0; i < WARMUP; i++) {
      dryRun(body);
    }
    List<Long> nanos = new ArrayList<>(RUNS);
    for (int i = 0; i < RUNS; i++) {
      long start = System.nanoTime();
      dryRun(body);
      nanos.add(System.nanoTime() - start);
    }
    nanos.sort(null);
    double p50 = nanos.get(RUNS / 2 - 1) / 1_000_000.0;
    double p95 = nanos.get((int) Math.ceil(RUNS * 0.95) - 1) / 1_000_000.0;
    log.info("Dry-run validation over {} runs: p50 {} ms, p95 {} ms", RUNS, p50, p95);

    assertThat(p95).isLessThan(LIMIT_MILLIS);
  }

  private void dryRun(Map<String, Object> body) throws Exception {
    mockMvc
        .perform(withJson(as(SCHEDULER, post("/api/v1/assignments/validate")), body))
        .andExpect(status().isOk());
  }
}
