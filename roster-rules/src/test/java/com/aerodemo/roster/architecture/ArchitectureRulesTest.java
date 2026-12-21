package com.aerodemo.roster.architecture;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aerodemo.roster.api.archfixtures.ClockConfig;
import com.aerodemo.roster.api.archfixtures.FakeApiService;
import com.aerodemo.roster.persistence.archfixtures.RepositoryThatUsesApi;
import com.aerodemo.roster.rules.archfixtures.RandomUsers;
import com.aerodemo.roster.rules.archfixtures.RuleThatUsesApi;
import com.aerodemo.roster.rules.archfixtures.TimeReaders;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;

/**
 * Proves each architecture rule actually catches a violation, so a green ArchitectureTest is not
 * green only because the modules are still empty.
 */
class ArchitectureRulesTest {

  private static JavaClasses importClasses(Class<?>... classes) {
    return new ClassFileImporter().importClasses(classes);
  }

  @Test
  void rulesModuleDependingOnAnotherModuleIsRejected() {
    JavaClasses classes = importClasses(RuleThatUsesApi.class, FakeApiService.class);

    assertThatThrownBy(() -> ArchitectureRules.RULES_MODULE_IS_PURE_JAVA.check(classes))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("RuleThatUsesApi");
  }

  @Test
  void persistenceDependingOnApiBreaksModuleDirection() {
    JavaClasses classes = importClasses(RepositoryThatUsesApi.class, FakeApiService.class);

    assertThatThrownBy(() -> ArchitectureRules.MODULE_DEPENDENCY_DIRECTION.check(classes))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("RepositoryThatUsesApi");
  }

  @Test
  void rulesDependingOnApiBreaksModuleDirection() {
    JavaClasses classes = importClasses(RuleThatUsesApi.class, FakeApiService.class);

    assertThatThrownBy(() -> ArchitectureRules.MODULE_DEPENDENCY_DIRECTION.check(classes))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("RuleThatUsesApi");
  }

  @Test
  void instantNowIsRejected() {
    JavaClasses classes = importClasses(TimeReaders.ReadsInstantNow.class);

    assertThatThrownBy(() -> ArchitectureRules.NO_SYSTEM_CLOCK_OUTSIDE_CLOCK_CONFIG.check(classes))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("Instant.now()");
  }

  @Test
  void localDateNowWithZoneIsRejected() {
    JavaClasses classes = importClasses(TimeReaders.ReadsLocalDateNowWithZone.class);

    assertThatThrownBy(() -> ArchitectureRules.NO_SYSTEM_CLOCK_OUTSIDE_CLOCK_CONFIG.check(classes))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("LocalDate.now(");
  }

  @Test
  void systemClockOutsideClockConfigIsRejected() {
    JavaClasses classes = importClasses(TimeReaders.CreatesSystemClock.class);

    assertThatThrownBy(() -> ArchitectureRules.NO_SYSTEM_CLOCK_OUTSIDE_CLOCK_CONFIG.check(classes))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("Clock.systemDefaultZone()");
  }

  @Test
  void injectedClockAndClockConfigAreAllowed() {
    JavaClasses classes = importClasses(TimeReaders.ReadsInjectedClock.class, ClockConfig.class);

    assertThatCode(() -> ArchitectureRules.NO_SYSTEM_CLOCK_OUTSIDE_CLOCK_CONFIG.check(classes))
        .doesNotThrowAnyException();
  }

  @Test
  void unseededRandomIsRejected() {
    JavaClasses classes =
        importClasses(RandomUsers.CreatesUnseededRandom.class, RandomUsers.CallsMathRandom.class);

    assertThatThrownBy(() -> ArchitectureRules.RULES_USE_NO_UNSEEDED_RANDOM.check(classes))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("Random.<init>()")
        .hasMessageContaining("Math.random()");
  }

  @Test
  void seededRandomIsAllowed() {
    JavaClasses classes = importClasses(RandomUsers.TakesSeed.class);

    assertThatCode(() -> ArchitectureRules.RULES_USE_NO_UNSEEDED_RANDOM.check(classes))
        .doesNotThrowAnyException();
  }
}
