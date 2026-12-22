package com.aerodemo.roster.solver.config;

import com.aerodemo.roster.persistence.PersistenceConfig;
import com.aerodemo.roster.persistence.rules.RuleSettingsConfig;
import com.aerodemo.roster.solver.worker.OrToolsNative;
import com.aerodemo.roster.solver.worker.SolverProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/**
 * Wires the worker (PRD 17.1): persistence, the shared rule settings, and the OR-Tools native
 * libraries. The libraries load while the context starts, so a worker that cannot load them stops
 * with a clear error instead of failing its first run.
 */
@Configuration(proxyBeanMethods = false)
@Import({PersistenceConfig.class, RuleSettingsConfig.class})
@EnableConfigurationProperties(SolverProperties.class)
public class WorkerConfig {

  WorkerConfig() {
    OrToolsNative.load();
  }

  /** Readiness includes the native libraries (PRD 21.1); reaching here means they loaded. */
  @Bean
  HealthIndicator ortoolsHealthIndicator() {
    return () -> Health.up().withDetail("library", "ortools-java").build();
  }
}
