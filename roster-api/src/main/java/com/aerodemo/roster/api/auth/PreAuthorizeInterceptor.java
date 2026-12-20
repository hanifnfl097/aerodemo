package com.aerodemo.roster.api.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.authorization.method.PreAuthorizeAuthorizationManager;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.util.SimpleMethodInvocation;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Evaluates a handler's {@code @PreAuthorize} before Spring MVC binds and validates its arguments,
 * so a role outside the matrix gets 403 even when its request body is invalid (PRD 14, item 3).
 * Method security still runs on the call itself; expressions here may only use roles, not
 * arguments, which holds for every controller.
 */
@Configuration(proxyBeanMethods = false)
class PreAuthorizeInterceptor implements HandlerInterceptor, WebMvcConfigurer {

  private final PreAuthorizeAuthorizationManager manager = new PreAuthorizeAuthorizationManager();

  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    registry.addInterceptor(this);
  }

  @Override
  public boolean preHandle(
      HttpServletRequest request, HttpServletResponse response, Object handler) {
    if (handler instanceof HandlerMethod method && method.hasMethodAnnotation(PreAuthorize.class)) {
      AuthorizationResult result =
          manager.authorize(
              () -> SecurityContextHolder.getContext().getAuthentication(),
              new SimpleMethodInvocation(method.getBean(), method.getMethod()));
      if (result != null && !result.isGranted()) {
        throw new AccessDeniedException("Role not allowed for " + method.getShortLogMessage());
      }
    }
    return true;
  }
}
