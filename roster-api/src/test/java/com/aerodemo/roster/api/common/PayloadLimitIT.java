package com.aerodemo.roster.api.common;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.AbstractApiIT;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/** PRD 21.2: request bodies above 1 MB get 413 PAYLOAD_TOO_LARGE (ADR 0002). */
class PayloadLimitIT extends AbstractApiIT {

  private static final int ONE_MB = 1024 * 1024;

  /** A JSON document of exactly {@code size} bytes. */
  private static byte[] json(int size) {
    String prefix = "{\"name\":\"";
    String suffix = "\"}";
    return (prefix + "x".repeat(size - prefix.length() - suffix.length()) + suffix)
        .getBytes(StandardCharsets.UTF_8);
  }

  @Test
  void bodyOneByteOverTheLimitIsRejected() throws Exception {
    mockMvc
        .perform(
            as(SCHEDULER, post("/api/v1/roster-periods"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(ONE_MB + 1)))
        .andExpect(status().isContentTooLarge())
        .andExpect(jsonPath("$.code").value("PAYLOAD_TOO_LARGE"));
  }

  @Test
  void bodyAtTheLimitIsRead() throws Exception {
    // Exactly 1 MB passes the filter and fails validation instead (name longer than 60).
    mockMvc
        .perform(
            as(SCHEDULER, post("/api/v1/roster-periods"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(ONE_MB)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
  }
}
