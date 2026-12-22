package com.aerodemo.roster.api.validation;

import com.aerodemo.roster.api.common.RosterProperties;
import com.aerodemo.roster.persistence.rules.RuleSettings;
import com.aerodemo.roster.persistence.rules.RuleSettingsConfig;
import com.aerodemo.roster.rules.MessageCatalog;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/**
 * Rule settings come from roster-persistence (shared with the solver); the API adds the message
 * catalog and the startup check that pairing gaps leave room for the minimum rest.
 */
@Configuration(proxyBeanMethods = false)
@Import(RuleSettingsConfig.class)
class RuleEngineConfig {

  RuleEngineConfig(RosterProperties roster, RuleSettings settings) {
    RuleConfigConsistency.requireLayoverCoversRest(
        roster.pairing().minLayoverGap(), settings.config());
  }

  /** Indonesian violation texts of PRD 11, shared with violations the API raises itself. */
  @Bean
  MessageCatalog messageCatalog() {
    return MessageCatalog.load();
  }
}
