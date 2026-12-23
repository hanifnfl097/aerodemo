package com.aerodemo.roster.api.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.AbstractApiIT;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/** Outside the demo profile the reset endpoint answers as if it did not exist (PRD 13.12). */
@TestPropertySource(properties = "roster.demo.reset-enabled=false")
class DemoDataResetDisabledIT extends AbstractApiIT {

  @Test
  void resetIsNotFound() throws Exception {
    long crew = jdbc.queryForObject("select count(*) from crew_members", Long.class);

    mockMvc
        .perform(as(ADMIN, post("/api/v1/admin/demo-data/reset")))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));

    assertThat(jdbc.queryForObject("select count(*) from crew_members", Long.class))
        .isEqualTo(crew);
  }
}
