package com.aerodemo.roster.solver.testsupport;

import com.aerodemo.roster.persistence.demo.PasswordHasher;
import com.aerodemo.roster.testsupport.DatabaseCleaner;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;

/** Beans the API provides in production, replaced by simple test versions. */
@TestConfiguration(proxyBeanMethods = false)
public class SolverTestBeans {

  /** Not a real hash: the worker never checks passwords; the demo seeder only stores one. */
  @Bean
  PasswordHasher passwordHasher() {
    return raw -> "test-hash:" + raw.length();
  }

  @Bean
  DatabaseCleaner databaseCleaner(JdbcTemplate jdbc) {
    return new DatabaseCleaner(jdbc);
  }
}
