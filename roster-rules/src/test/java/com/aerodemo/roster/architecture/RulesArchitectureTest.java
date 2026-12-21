package com.aerodemo.roster.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Applies the architecture rules to the production classes of roster-rules itself. */
class RulesArchitectureTest {

  private static JavaClasses production;

  @BeforeAll
  static void importProduction() {
    production = ArchitectureRules.importProductionClasses();
  }

  @Test
  void rulesModuleIsPureJava() {
    ArchitectureRules.RULES_MODULE_IS_PURE_JAVA.check(production);
  }

  @Test
  void rulesModuleDoesNotReadSystemClock() {
    ArchitectureRules.NO_SYSTEM_CLOCK_OUTSIDE_CLOCK_CONFIG.check(production);
  }

  @Test
  void rulesModuleUsesNoUnseededRandom() {
    ArchitectureRules.RULES_USE_NO_UNSEEDED_RANDOM.check(production);
  }
}
