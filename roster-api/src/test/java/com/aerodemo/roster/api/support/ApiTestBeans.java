package com.aerodemo.roster.api.support;

import com.aerodemo.roster.testsupport.DatabaseCleaner;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

@TestConfiguration(proxyBeanMethods = false)
public class ApiTestBeans {

  @Bean
  @Primary
  MutableClock mutableClock() {
    return new MutableClock();
  }

  @Bean
  DatabaseCleaner databaseCleaner(JdbcTemplate jdbc) {
    return new DatabaseCleaner(jdbc);
  }
}
