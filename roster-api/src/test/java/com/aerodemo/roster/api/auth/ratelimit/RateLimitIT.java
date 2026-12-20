package com.aerodemo.roster.api.auth.ratelimit;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.AbstractApiIT;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** PRD 21.2 with small limits: login 3 per minute, other endpoints 5 per minute. */
@TestPropertySource(
    properties = {
      "roster.security.rate-limit.login-per-minute=3",
      "roster.security.rate-limit.other-per-minute=5"
    })
class RateLimitIT extends AbstractApiIT {

  private MockHttpServletRequestBuilder badLogin() {
    return withJson(
        post("/api/v1/auth/login"), Map.of("username", "nobody", "password", "wrong-password"));
  }

  @Test
  void loginIsLimitedPerAddressWithRetryAfter() throws Exception {
    for (int i = 0; i < 3; i++) {
      mockMvc.perform(badLogin()).andExpect(status().isUnauthorized());
    }

    mockMvc
        .perform(badLogin())
        .andExpect(status().isTooManyRequests())
        .andExpect(header().string("Retry-After", "20"))
        .andExpect(jsonPath("$.code").value("RATE_LIMITED"));

    clock.advance(Duration.ofSeconds(20));
    mockMvc.perform(badLogin()).andExpect(status().isUnauthorized());
  }

  @Test
  void otherEndpointsHaveTheirOwnBucket() throws Exception {
    for (int i = 0; i < 3; i++) {
      mockMvc.perform(badLogin()).andExpect(status().isUnauthorized());
    }
    for (int i = 0; i < 5; i++) {
      mockMvc.perform(get("/api/v1/airports")).andExpect(status().isUnauthorized());
    }

    mockMvc.perform(get("/api/v1/airports")).andExpect(status().isTooManyRequests());
  }

  @Test
  void addressesAreCountedSeparately() throws Exception {
    for (int i = 0; i < 3; i++) {
      mockMvc.perform(badLogin()).andExpect(status().isUnauthorized());
    }

    mockMvc
        .perform(
            badLogin()
                .with(
                    request -> {
                      request.setRemoteAddr("10.0.0.2");
                      return request;
                    }))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void forwardedForIsIgnoredUnlessTrusted() throws Exception {
    for (int i = 0; i < 3; i++) {
      mockMvc
          .perform(badLogin().header("X-Forwarded-For", "203.0.113." + i))
          .andExpect(status().isUnauthorized());
    }

    mockMvc
        .perform(badLogin().header("X-Forwarded-For", "203.0.113.99"))
        .andExpect(status().isTooManyRequests());
  }

  @Test
  void healthProbesAreNotLimited() throws Exception {
    for (int i = 0; i < 10; i++) {
      mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
  }
}
