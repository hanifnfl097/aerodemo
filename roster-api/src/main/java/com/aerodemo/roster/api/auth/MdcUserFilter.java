package com.aerodemo.roster.api.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.MDC;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.filter.OncePerRequestFilter;

/** Adds {@code userId} and {@code role} of the authenticated caller to the MDC (PRD 21.1). */
class MdcUserFilter extends OncePerRequestFilter {

  static final String USER_ID = "userId";
  static final String ROLE = "role";

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication != null && authentication.getPrincipal() instanceof Jwt jwt) {
      MDC.put(USER_ID, jwt.getSubject());
      MDC.put(ROLE, jwt.getClaimAsString(AccessTokens.CLAIM_ROLE));
    }
    try {
      chain.doFilter(request, response);
    } finally {
      MDC.remove(USER_ID);
      MDC.remove(ROLE);
    }
  }
}
