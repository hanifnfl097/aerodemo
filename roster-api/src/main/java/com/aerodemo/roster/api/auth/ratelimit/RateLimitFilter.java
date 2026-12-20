package com.aerodemo.roster.api.auth.ratelimit;

import com.aerodemo.roster.api.common.RosterProperties;
import com.aerodemo.roster.api.common.error.ApiErrors;
import com.aerodemo.roster.api.common.error.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * In-memory token bucket per client IP (PRD 21.2): login 10 per minute, everything else 300 per
 * minute, both configurable. Runs before Spring Security so unauthenticated floods are limited too.
 * Actuator probes are exempt so a busy client cannot make the container look unhealthy.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RateLimitFilter extends OncePerRequestFilter {

  private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);

  static final String LOGIN_PATH = "/api/v1/auth/login";

  /** Above this many tracked clients, idle (full) buckets are dropped. */
  private static final int CLEANUP_THRESHOLD = 10_000;

  private final Map<String, TokenBucket> buckets = new ConcurrentHashMap<>();
  private final RosterProperties.RateLimit limits;
  private final boolean trustForwardedHeaders;
  private final ApiErrors errors;
  private final Clock clock;

  public RateLimitFilter(RosterProperties properties, ApiErrors errors, Clock clock) {
    this.limits = properties.security().rateLimit();
    this.trustForwardedHeaders = properties.security().trustForwardedHeaders();
    this.errors = errors;
    this.clock = clock;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return !limits.enabled() || request.getRequestURI().startsWith("/actuator/");
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    boolean login = LOGIN_PATH.equals(request.getRequestURI());
    int perMinute = login ? limits.loginPerMinute() : limits.otherPerMinute();
    String key = (login ? "login|" : "other|") + clientIp(request);
    long now = clock.millis();

    if (buckets.size() > CLEANUP_THRESHOLD) {
      buckets.values().removeIf(bucket -> bucket.isFull(now));
    }
    long waitMillis =
        buckets.computeIfAbsent(key, k -> new TokenBucket(perMinute, now)).tryConsume(now);
    if (waitMillis > 0) {
      long retryAfterSeconds = Math.max(1L, (waitMillis + 999L) / 1000L);
      log.warn(
          "RATE_LIMITED bucket={} retryAfter={}s", login ? "login" : "other", retryAfterSeconds);
      response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(retryAfterSeconds));
      errors.write(ErrorCode.RATE_LIMITED, request, response);
      return;
    }
    chain.doFilter(request, response);
  }

  /** X-Forwarded-For is only believed behind a trusted proxy, otherwise anyone could spoof it. */
  private String clientIp(HttpServletRequest request) {
    if (trustForwardedHeaders) {
      String forwarded = request.getHeader("X-Forwarded-For");
      if (forwarded != null && !forwarded.isBlank()) {
        int comma = forwarded.indexOf(',');
        return (comma < 0 ? forwarded : forwarded.substring(0, comma)).trim();
      }
    }
    return request.getRemoteAddr();
  }

  /** Forgets every bucket; for tests that share one application context. */
  public void reset() {
    buckets.clear();
  }
}
