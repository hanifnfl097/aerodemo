package com.aerodemo.roster.api;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aerodemo.archfixtures.BadControllers;
import com.aerodemo.roster.api.archcyclea.UsesB;
import com.aerodemo.roster.api.archcycleb.UsesA;
import com.aerodemo.roster.architecture.ArchitectureRules;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Architecture rules over api, persistence and rules production classes (PRD 5, 14, 20). */
class ApiArchitectureTest {

  private static JavaClasses production;

  @BeforeAll
  static void importProduction() {
    production = ArchitectureRules.importProductionClasses();
  }

  private static JavaClasses fixtures(Class<?>... classes) {
    return new ClassFileImporter().importClasses(classes);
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

  @Test
  void controllersDoNotReturnEntities() {
    ArchitectureRules.CONTROLLERS_DO_NOT_RETURN_PERSISTENCE_TYPES.check(production);
  }

  @Test
  void noFieldInjection() {
    ArchitectureRules.NO_FIELD_INJECTION.check(production);
  }

  @Test
  void featurePackagesHaveNoCycles() {
    ArchitectureRules.API_FEATURE_PACKAGES_ARE_FREE_OF_CYCLES.check(production);
  }

  @Test
  void everyHandlerDeclaresPreAuthorize() {
    ArchitectureRules.HANDLERS_DECLARE_PRE_AUTHORIZE.check(production);
  }

  // ---- the rules really catch violations ----

  @Test
  void entityReturnedDirectlyOrInsideGenericsIsRejected() {
    assertThatThrownBy(
            () ->
                ArchitectureRules.CONTROLLERS_DO_NOT_RETURN_PERSISTENCE_TYPES.check(
                    fixtures(BadControllers.ReturnsEntityInGeneric.class)))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("Airport");
    assertThatThrownBy(
            () ->
                ArchitectureRules.CONTROLLERS_DO_NOT_RETURN_PERSISTENCE_TYPES.check(
                    fixtures(BadControllers.ReturnsEntity.class)))
        .isInstanceOf(AssertionError.class);
    assertThatCode(
            () ->
                ArchitectureRules.CONTROLLERS_DO_NOT_RETURN_PERSISTENCE_TYPES.check(
                    fixtures(BadControllers.WellBehaved.class)))
        .doesNotThrowAnyException();
  }

  @Test
  void handlerWithoutPreAuthorizeIsRejected() {
    assertThatThrownBy(
            () ->
                ArchitectureRules.HANDLERS_DECLARE_PRE_AUTHORIZE.check(
                    fixtures(BadControllers.WithoutPreAuthorize.class)))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("open()");
    assertThatCode(
            () ->
                ArchitectureRules.HANDLERS_DECLARE_PRE_AUTHORIZE.check(
                    fixtures(BadControllers.WellBehaved.class)))
        .doesNotThrowAnyException();
  }

  @Test
  void fieldInjectionIsRejected() {
    assertThatThrownBy(
            () ->
                ArchitectureRules.NO_FIELD_INJECTION.check(
                    fixtures(BadControllers.FieldInjected.class)))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("clock");
  }

  @Test
  void featurePackageCycleIsRejected() {
    assertThatThrownBy(
            () ->
                ArchitectureRules.API_FEATURE_PACKAGES_ARE_FREE_OF_CYCLES.check(
                    fixtures(UsesA.class, UsesB.class)))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("archcycle");
  }
}
