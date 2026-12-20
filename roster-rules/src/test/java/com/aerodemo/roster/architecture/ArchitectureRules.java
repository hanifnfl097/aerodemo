package com.aerodemo.roster.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.Year;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.util.Set;

/**
 * Architecture rules from PRD 4 and 20, shared by every module through the roster-rules test jar.
 */
public final class ArchitectureRules {

  public static final String BASE_PACKAGE = "com.aerodemo.roster";

  /** The only class allowed to read the system clock. */
  public static final String CLOCK_CONFIG_SIMPLE_NAME = "ClockConfig";

  private static final String RULES = BASE_PACKAGE + ".rules..";
  private static final String PERSISTENCE = BASE_PACKAGE + ".persistence..";
  private static final String API = BASE_PACKAGE + ".api..";
  private static final String SOLVER = BASE_PACKAGE + ".solver..";

  /** Rule 1: roster-rules is plain Java, independent of Spring, JPA and the other modules. */
  public static final ArchRule RULES_MODULE_IS_PURE_JAVA =
      noClasses()
          .that()
          .resideInAPackage(RULES)
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "org.springframework..",
              "jakarta.persistence..",
              "org.hibernate..",
              PERSISTENCE,
              API,
              SOLVER)
          .as("roster-rules must not depend on Spring, JPA or other roster modules")
          .allowEmptyShould(true);

  /** Rule 2: api -> persistence -> rules and solver -> persistence -> rules, never backwards. */
  public static final ArchRule MODULE_DEPENDENCY_DIRECTION =
      layeredArchitecture()
          .consideringOnlyDependenciesInAnyPackage(BASE_PACKAGE + "..")
          .withOptionalLayers(true)
          .layer("Rules")
          .definedBy(RULES)
          .layer("Persistence")
          .definedBy(PERSISTENCE)
          .layer("Api")
          .definedBy(API)
          .layer("Solver")
          .definedBy(SOLVER)
          .whereLayer("Api")
          .mayNotBeAccessedByAnyLayer()
          .whereLayer("Solver")
          .mayNotBeAccessedByAnyLayer()
          .whereLayer("Persistence")
          .mayOnlyBeAccessedByLayers("Api", "Solver")
          .whereLayer("Rules")
          .mayOnlyBeAccessedByLayers("Persistence", "Api", "Solver")
          .as("module dependencies must follow PRD 4: api|solver -> persistence -> rules");

  private static final Set<String> TIME_TYPES_WITH_NOW =
      Set.of(
          Instant.class.getName(),
          LocalDate.class.getName(),
          LocalDateTime.class.getName(),
          LocalTime.class.getName(),
          ZonedDateTime.class.getName(),
          OffsetDateTime.class.getName(),
          Year.class.getName(),
          YearMonth.class.getName());

  private static final DescribedPredicate<JavaMethodCall> READS_SYSTEM_CLOCK =
      new DescribedPredicate<>("read the system clock") {
        @Override
        public boolean test(JavaMethodCall call) {
          String owner = call.getTargetOwner().getName();
          String name = call.getName();
          if (owner.equals(Clock.class.getName())) {
            return name.startsWith("system");
          }
          if (TIME_TYPES_WITH_NOW.contains(owner) && name.equals("now")) {
            // now(Clock) is the sanctioned form; now() and now(ZoneId) read the system clock.
            return call.getTarget().getRawParameterTypes().stream()
                .map(JavaClass::getName)
                .noneMatch(Clock.class.getName()::equals);
          }
          return false;
        }
      };

  /** Rule 3: time comes from an injected Clock bean, never from the system clock directly. */
  public static final ArchRule NO_SYSTEM_CLOCK_OUTSIDE_CLOCK_CONFIG =
      noClasses()
          .that()
          .doNotHaveSimpleName(CLOCK_CONFIG_SIMPLE_NAME)
          .should()
          .callMethodWhere(READS_SYSTEM_CLOCK)
          .as(
              "only "
                  + CLOCK_CONFIG_SIMPLE_NAME
                  + " may call Instant.now(), LocalDate.now() or Clock.system*()")
          .allowEmptyShould(true);

  /** Excludes this test jar itself, which holds deliberate violations used as fixtures. */
  private static final ImportOption DO_NOT_INCLUDE_TEST_JARS =
      location -> !location.contains("-tests.jar");

  private ArchitectureRules() {}

  /** Imports every production class of all roster modules visible on the classpath. */
  public static JavaClasses importProductionClasses() {
    return new ClassFileImporter()
        .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
        .withImportOption(DO_NOT_INCLUDE_TEST_JARS)
        .importPackages(BASE_PACKAGE);
  }
}
