package com.aerodemo.roster.testsupport.persistence;

import com.aerodemo.roster.persistence.demo.PasswordHasher;
import com.aerodemo.roster.persistence.rules.RuleSettings;
import com.aerodemo.roster.rules.RuleEngine;
import com.aerodemo.roster.rules.testing.TestRules;
import com.aerodemo.roster.rules.testing.Wib;
import com.aerodemo.roster.testsupport.DatabaseCleaner;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;

/** Beans the API normally provides, replaced by simple test versions. */
@TestConfiguration(proxyBeanMethods = false)
public class PersistenceTestBeans {

  /** Not a real hash: persistence tests only check that a value is stored. */
  @Bean
  PasswordHasher passwordHasher() {
    return raw -> "test-hash:" + raw.length();
  }

  /** The PRD 10 limits, as the API would build them from its configuration. */
  @Bean
  RuleSettings ruleSettings() {
    return new RuleSettings(TestRules.defaults(), Wib.ZONE, RuleEngine.standard());
  }

  @Bean
  DatabaseCleaner databaseCleaner(JdbcTemplate jdbc) {
    return new DatabaseCleaner(jdbc);
  }
}
