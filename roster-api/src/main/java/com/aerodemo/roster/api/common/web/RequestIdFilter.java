package com.aerodemo.roster.api.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Accepts or creates {@code X-Request-Id}, returns it on the response and puts it in the MDC so
 * every log line of the request carries it (PRD 12, 21.1). Runs before every other filter.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

  public static final String HEADER = "X-Request-Id";
  public static final String ATTRIBUTE = RequestIdFilter.class.getName() + ".requestId";
  public static final String MDC_KEY = "requestId";

  /** Client ids are echoed into logs and headers, so only a short, harmless alphabet is kept. */
  private static final Pattern ACCEPTED = Pattern.compile("[A-Za-z0-9._-]{1,64}");

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String incoming = request.getHeader(HEADER);
    String requestId =
        incoming != null && ACCEPTED.matcher(incoming).matches()
            ? incoming
            : UUID.randomUUID().toString();
    request.setAttribute(ATTRIBUTE, requestId);
    response.setHeader(HEADER, requestId);
    MDC.put(MDC_KEY, requestId);
    try {
      chain.doFilter(request, response);
    } finally {
      MDC.remove(MDC_KEY);
    }
  }

  /** Request id of the current request, also when called outside the filter (tests). */
  public static String currentId(HttpServletRequest request) {
    Object value = request.getAttribute(ATTRIBUTE);
    if (value != null) {
      return value.toString();
    }
    String fromMdc = MDC.get(MDC_KEY);
    return fromMdc != null ? fromMdc : UUID.randomUUID().toString();
  }
}
