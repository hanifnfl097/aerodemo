package com.aerodemo.roster.api.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.AbstractApiIT;
import com.aerodemo.roster.persistence.demo.DemoDataConstants;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** PRD 13.12 {@code POST /admin/demo-data/reset}. */
class DemoDataResetIT extends AbstractApiIT {

  private long count(String table) {
    return jdbc.queryForObject("select count(*) from " + table, Long.class);
  }

  @Test
  void resetPutsTheSeedBackAndEndsEverySession() throws Exception {
    long assignments = count("assignments");
    UUID oldAdmin = userId(ADMIN);
    token(SCHEDULER);
    jdbc.update("delete from assignments");
    jdbc.update(
        "update crew_members set full_name = 'Diubah Saat Demo' where employee_no = 'AD-1003'");

    mockMvc
        .perform(as(ADMIN, post("/api/v1/admin/demo-data/reset")))
        .andExpect(status().isNoContent());

    assertThat(count("crew_members")).isEqualTo(DemoDataConstants.CREW_MEMBERS);
    assertThat(count("users")).isEqualTo(DemoDataConstants.USERS);
    assertThat(count("assignments")).isEqualTo(assignments);
    assertThat(count("refresh_tokens")).isZero();
    assertThat(
            jdbc.queryForObject(
                "select full_name from crew_members where employee_no = 'AD-1003'", String.class))
        .isNotEqualTo("Diubah Saat Demo");
    // Accounts are created anew, so tokens issued before the reset no longer name a user.
    assertThat(userId(ADMIN)).isNotEqualTo(oldAdmin);
    forgetTokens();
    assertThat(loginJson(SCHEDULER, DEMO_PASSWORD).<String>read("$.accessToken")).isNotBlank();
  }

  @Test
  void onlyAdminsMayReset() throws Exception {
    mockMvc
        .perform(as(SCHEDULER, post("/api/v1/admin/demo-data/reset")))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    mockMvc
        .perform(as(CREW, post("/api/v1/admin/demo-data/reset")))
        .andExpect(status().isForbidden());
  }
}
