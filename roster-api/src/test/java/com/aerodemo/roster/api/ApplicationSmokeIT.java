package com.aerodemo.roster.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.AbstractApiIT;
import java.time.Clock;
import java.time.ZoneOffset;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

/** The API context starts against a real PostgreSQL and reports healthy. */
class ApplicationSmokeIT extends AbstractApiIT {

  @Autowired Clock injectedClock;
  @Autowired Flyway flyway;

  @ParameterizedTest
  @ValueSource(
      strings = {"/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness"})
  void healthEndpointsReportUpWithoutToken(String path) throws Exception {
    mockMvc
        .perform(get(path))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("UP"))
        .andExpect(jsonPath("$.components").doesNotExist());
  }

  @Test
  void clockBeanIsUtc() {
    assertThat(injectedClock.getZone()).isEqualTo(ZoneOffset.UTC);
  }

  @Test
  void flywayRanWithoutPendingMigrations() {
    assertThat(flyway.info().pending()).isEmpty();
  }
}
