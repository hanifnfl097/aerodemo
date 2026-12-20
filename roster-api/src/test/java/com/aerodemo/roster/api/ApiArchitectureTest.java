package com.aerodemo.roster.api;

import com.aerodemo.roster.architecture.ArchitectureRules;
import com.tngtech.archunit.core.domain.JavaClasses;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Architecture rules over api, persistence and rules production classes (PRD 20). */
class ApiArchitectureTest {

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
  void moduleDependenciesFollowPrd() {
    ArchitectureRules.MODULE_DEPENDENCY_DIRECTION.check(production);
  }

  @Test
  void onlyClockConfigReadsSystemClock() {
    ArchitectureRules.NO_SYSTEM_CLOCK_OUTSIDE_CLOCK_CONFIG.check(production);
  }
}
