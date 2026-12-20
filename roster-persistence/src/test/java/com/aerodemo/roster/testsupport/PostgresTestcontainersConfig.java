package com.aerodemo.roster.testsupport;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * One real PostgreSQL 16 per test JVM (PRD 4: no H2), shared by every Spring test context of a
 * module so a context with extra properties does not start a second container.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresTestcontainersConfig {

  public static final DockerImageName POSTGRES_IMAGE = DockerImageName.parse("postgres:16-alpine");

  private static final PostgreSQLContainer CONTAINER = new PostgreSQLContainer(POSTGRES_IMAGE);

  @Bean
  @ServiceConnection
  PostgreSQLContainer postgres() {
    return CONTAINER;
  }
}
