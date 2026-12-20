package com.aerodemo.roster.api.common.error;

import com.aerodemo.roster.api.common.web.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Builds {@link ApiError} bodies and writes them from places outside Spring MVC (security entry
 * point, access denied handler, rate limit filter), so every error looks the same.
 */
@Component
public class ApiErrors {

  private final ApiMessages messages;
  private final Clock clock;
  private final JsonMapper jsonMapper;

  public ApiErrors(ApiMessages messages, Clock clock, JsonMapper jsonMapper) {
    this.messages = messages;
    this.clock = clock;
    this.jsonMapper = jsonMapper;
  }

  public ApiError build(
      ErrorCode code,
      HttpServletRequest request,
      List<ApiError.FieldIssue> details,
      Long currentVersion) {
    return build(code, request, details, List.of(), currentVersion);
  }

  public ApiError build(
      ErrorCode code,
      HttpServletRequest request,
      List<ApiError.FieldIssue> details,
      List<ViolationResponse> violations,
      Long currentVersion) {
    return new ApiError(
        code.status().value(),
        code.name(),
        messages.error(code),
        RequestIdFilter.currentId(request),
        Instant.now(clock),
        details == null || details.isEmpty() ? null : List.copyOf(details),
        violations == null || violations.isEmpty() ? null : List.copyOf(violations),
        currentVersion);
  }

  public ApiError build(ErrorCode code, HttpServletRequest request) {
    return build(code, request, null, null);
  }

  public void write(ErrorCode code, HttpServletRequest request, HttpServletResponse response)
      throws IOException {
    ApiError body = build(code, request);
    response.setStatus(body.status());
    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    jsonMapper.writeValue(response.getOutputStream(), body);
  }
}
