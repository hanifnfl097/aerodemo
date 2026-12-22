package com.aerodemo.roster.persistence.rules;

import com.aerodemo.roster.rules.RuleEngine;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * Builds the rule configuration of PRD 10 once from {@code roster.rules.*}, {@code roster.duty.*}
 * and {@code roster.calendar-zone}. The API and the solver import it, so both validate with the
 * same numbers (ADR 0002 item 48). Not annotated: it is imported, not component-scanned, so modules
 * that build their own settings (persistence tests) are unaffected.
 */
@EnableConfigurationProperties({RulesProperties.class, DutyProperties.class})
public class RuleSettingsConfig {

  @Bean
  RuleSettings ruleSettings(
      RulesProperties rules,
      DutyProperties duty,
      @Value("${roster.calendar-zone}") ZoneId calendarZone) {
    return new RuleSettings(rules.toConfig(duty.offsets()), calendarZone, RuleEngine.standard());
  }
}
