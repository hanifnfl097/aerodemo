package com.aerodemo.roster.persistence.rules;

import com.aerodemo.roster.rules.RuleEngine;
import com.aerodemo.roster.rules.RulesConfig;
import java.time.ZoneId;
import java.util.Objects;

/**
 * Rule limits and calendar zone as the application configured them ({@code roster.rules.*}, {@code
 * roster.duty.*}, {@code roster.calendar-zone}). The API builds this bean from its properties (PRD
 * 10); persistence code such as the demo seeder only consumes it.
 */
public record RuleSettings(RulesConfig config, ZoneId zone, RuleEngine engine) {

  public RuleSettings {
    Objects.requireNonNull(config, "config");
    Objects.requireNonNull(zone, "zone");
    Objects.requireNonNull(engine, "engine");
  }
}
