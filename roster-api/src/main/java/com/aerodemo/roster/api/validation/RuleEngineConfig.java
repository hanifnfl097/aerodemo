package com.aerodemo.roster.api.validation;

import com.aerodemo.roster.api.common.RosterProperties;
import com.aerodemo.roster.persistence.rules.RuleSettings;
import com.aerodemo.roster.rules.MessageCatalog;
import com.aerodemo.roster.rules.RuleEngine;
import com.aerodemo.roster.rules.RulesConfig;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Builds the rule configuration of PRD 10 once; the seeder and the API share it. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RulesProperties.class)
class RuleEngineConfig {

  /** Indonesian violation texts of PRD 11, shared with violations the API raises itself. */
  @Bean
  MessageCatalog messageCatalog() {
    return MessageCatalog.load();
  }

  @Bean
  RuleSettings ruleSettings(RosterProperties roster, RulesProperties rules) {
    RulesConfig config = rules.toConfig(roster.duty().offsets());
    RuleConfigConsistency.requireLayoverCoversRest(roster.pairing().minLayoverGap(), config);
    return new RuleSettings(config, roster.calendarZone(), RuleEngine.standard());
  }
}
