package com.aerodemo.roster.api.common.web;

import com.aerodemo.roster.api.common.RosterProperties;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.method.HandlerTypePredicate;
import org.springframework.web.servlet.config.annotation.PathMatchConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Base path {@code /api/v1} for every controller of this application and CORS (PRD 12). */
@Configuration(proxyBeanMethods = false)
public class WebConfig implements WebMvcConfigurer {

  public static final String API_PREFIX = "/api/v1";

  @Override
  public void configurePathMatch(PathMatchConfigurer configurer) {
    configurer.addPathPrefix(
        API_PREFIX,
        HandlerTypePredicate.forBasePackage("com.aerodemo.roster.api")
            .and(HandlerTypePredicate.forAnnotation(RestController.class)));
  }

  /** Used by Spring Security's CORS filter. No origins configured means no CORS mapping. */
  @Bean
  CorsConfigurationSource corsConfigurationSource(RosterProperties properties) {
    UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
    List<String> origins = properties.cors().allowedOrigins();
    if (!origins.isEmpty()) {
      CorsConfiguration cors = new CorsConfiguration();
      cors.setAllowedOrigins(origins);
      cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
      cors.setAllowedHeaders(
          List.of(
              HttpHeaders.AUTHORIZATION,
              HttpHeaders.CONTENT_TYPE,
              HttpHeaders.IF_MATCH,
              RequestIdFilter.HEADER,
              "Idempotency-Key"));
      cors.setExposedHeaders(List.of(HttpHeaders.ETAG, RequestIdFilter.HEADER, "Retry-After"));
      cors.setMaxAge(3600L);
      source.registerCorsConfiguration("/**", cors);
    }
    return source;
  }
}
