package com.aerodemo.roster.api.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.AbstractApiIT;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/** PRD 12: one error format, request ids, framework errors mapped to codes. */
class ErrorFormatIT extends AbstractApiIT {

  @Test
  void clientRequestIdIsEchoedInHeaderAndBody() throws Exception {
    mockMvc
        .perform(get("/api/v1/auth/me").header("X-Request-Id", "trace-123"))
        .andExpect(status().isUnauthorized())
        .andExpect(header().string("X-Request-Id", "trace-123"))
        .andExpect(jsonPath("$.requestId").value("trace-123"))
        .andExpect(jsonPath("$.status").value(401))
        .andExpect(jsonPath("$.message").value("Anda belum login atau sesi sudah berakhir."))
        .andExpect(jsonPath("$.timestamp").value("2027-01-05T03:15:00Z"))
        .andExpect(jsonPath("$.details").doesNotExist());
  }

  @Test
  void requestIdIsGeneratedWhenMissingOrUnsafe() throws Exception {
    MvcResult generated = mockMvc.perform(get("/actuator/health")).andReturn();
    assertThat(generated.getResponse().getHeader("X-Request-Id")).hasSize(36);

    MvcResult unsafe =
        mockMvc
            .perform(get("/actuator/health").header("X-Request-Id", "bad id\nwith newline"))
            .andReturn();
    assertThat(unsafe.getResponse().getHeader("X-Request-Id")).hasSize(36);
  }

  @Test
  void brokenJsonIsMalformed() throws Exception {
    mockMvc
        .perform(
            as(ADMIN, post("/api/v1/airports"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"iataCode\": "))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
  }

  @Test
  void invalidUuidInPathIsMalformed() throws Exception {
    mockMvc
        .perform(as(ADMIN, get("/api/v1/airports/not-a-uuid")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
  }

  @Test
  void unknownPathIsNotFound() throws Exception {
    mockMvc
        .perform(as(ADMIN, get("/api/v1/no-such-thing")))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }

  @Test
  void wrongMethodAndMediaTypeHaveTheirOwnCodes() throws Exception {
    mockMvc
        .perform(as(ADMIN, delete("/api/v1/airports")))
        .andExpect(status().isMethodNotAllowed())
        .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    mockMvc
        .perform(as(ADMIN, post("/api/v1/airports")).contentType(MediaType.TEXT_PLAIN).content("x"))
        .andExpect(status().isUnsupportedMediaType())
        .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
  }

  @Test
  void securityHeadersArePresent() throws Exception {
    mockMvc
        .perform(as(ADMIN, get("/api/v1/airports")))
        .andExpect(header().string("X-Content-Type-Options", "nosniff"))
        .andExpect(header().string("X-Frame-Options", "DENY"));
  }

  @Test
  void corsIsOffWithoutConfiguredOrigins() throws Exception {
    mockMvc
        .perform(
            options("/api/v1/airports")
                .header(HttpHeaders.ORIGIN, "https://evil.example")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
        .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
  }
}
