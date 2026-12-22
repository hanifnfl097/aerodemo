package com.aerodemo.roster.solver.worker;

import static org.assertj.core.api.Assertions.assertThat;

import com.aerodemo.roster.persistence.demo.DemoDataConstants;
import com.aerodemo.roster.persistence.demo.DemoDataSeeder;
import com.aerodemo.roster.persistence.rules.RuleSettings;
import com.aerodemo.roster.persistence.solver.SolverRunStatus;
import com.aerodemo.roster.persistence.solver.SolverRunStore;
import com.aerodemo.roster.persistence.solver.SolverRunStore.Run;
import com.aerodemo.roster.solver.testsupport.SolverIntegrationTest;
import com.aerodemo.roster.testsupport.DatabaseCleaner;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The demo promise of M6 (ADR 0002): with the reserve crew, a run with the API defaults (60 s, four
 * search threads as on a 4-CPU host) fills every seat of the seed except the six of T7, so the
 * period can be published once T7 is deleted.
 */
@SolverIntegrationTest
@TestPropertySource(properties = "roster.solver.workers=4")
class SeedSolverIT {

  @Autowired SolverWorker worker;
  @Autowired SolverRunStore store;
  @Autowired DemoDataSeeder seeder;
  @Autowired RuleSettings settings;
  @Autowired JdbcTemplate jdbc;
  @Autowired JsonMapper json;
  @Autowired DatabaseCleaner cleaner;

  @Test
  void aDefaultRunFillsEverySeatButT7() {
    cleaner.truncateAll();
    seeder.seed(settings);
    UUID period =
        jdbc.queryForObject(
            "select id from roster_periods where start_date = date '2027-01-01'", UUID.class);
    UUID scheduler =
        jdbc.queryForObject(
            "select id from users where role = 'SCHEDULER' order by username limit 1", UUID.class);
    UUID runId =
        store.insert(
            period,
            scheduler,
            "{\"timeLimitSeconds\":60,\"lockExisting\":true,\"weights\":{\"fairness\":5}}");

    assertThat(worker.pollOnce()).isTrue();

    Run run = store.find(runId).orElseThrow();
    assertThat(run.status()).isEqualTo(SolverRunStatus.SUCCEEDED);
    JsonNode stats = json.readTree(run.stats());
    assertThat(stats.get("unfillablePairings").findValuesAsString("code"))
        .as("stats %s", run.stats())
        .containsExactly("P2701-T7-1");
    assertThat(stats.get("unfilledSlots").asInt())
        .as("stats %s", run.stats())
        .isEqualTo(DemoDataConstants.SEATS_PER_PAIRING);
  }
}
