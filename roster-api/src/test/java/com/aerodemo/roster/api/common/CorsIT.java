package com.aerodemo.roster.api.common;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.AbstractApiIT;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;

/** PRD 12: allowed origins from roster.cors.allowed-origins; ETag and X-Request-Id exposed. */
@TestPropertySource(properties = "roster.cors.allowed-origins=https://roster.example")
class CorsIT extends AbstractApiIT {

  @Test
  void preflightFromAllowedOriginSucceeds() throws Exception {
    mockMvc
        .perform(
            options("/api/v1/airports")
                .header(HttpHeaders.ORIGIN, "https://roster.example")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "PUT")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization,if-match"))
        .andExpect(status().isOk())
        .andExpect(
            header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "https://roster.example"));
  }

  @Test
  void responsesExposeETagAndRequestId() throws Exception {
    mockMvc
        .perform(
            as(CREW, get("/api/v1/airports")).header(HttpHeaders.ORIGIN, "https://roster.example"))
        .andExpect(status().isOk())
        .andExpect(
            header()
                .string(
                    HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS,
                    Matchers.allOf(
                        Matchers.containsString("ETag"), Matchers.containsString("X-Request-Id"))));
  }

  @Test
  void otherOriginsAreRejected() throws Exception {
    mockMvc
        .perform(
            options("/api/v1/airports")
                .header(HttpHeaders.ORIGIN, "https://evil.example")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
        .andExpect(status().isForbidden());
  }
}
