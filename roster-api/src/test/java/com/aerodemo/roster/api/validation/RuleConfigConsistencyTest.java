package com.aerodemo.roster.api.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aerodemo.roster.rules.RulesConfig;
import com.aerodemo.roster.rules.testing.TestRules;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/**
 * Startup check (ADR 0002 item 39): the shortest layover a pairing may have must leave every crew
 * group its minimum rest, otherwise a valid pairing could never be crewed.
 */
class RuleConfigConsistencyTest {

  private final RulesConfig defaults = TestRules.defaults();

  @Test
  void requiredLayoverIsTheLongestRestPlusReportAndRelease() {
    // Cockpit 9h + 60 min report + 30 min release; cabin 8h + 75 min + 30 min = 9h45.
    assertThat(RuleConfigConsistency.minimumLayover(defaults)).isEqualTo(Duration.ofMinutes(630));
  }

  @Test
  void layoverThatCoversTheRestIsAccepted() {
    RuleConfigConsistency.requireLayoverCoversRest(Duration.ofMinutes(630), defaults);
    RuleConfigConsistency.requireLayoverCoversRest(Duration.ofHours(11), defaults);
  }

  @Test
  void layoverOneMinuteShortIsRejectedWithTheNumbers() {
    assertThatThrownBy(
            () -> RuleConfigConsistency.requireLayoverCoversRest(Duration.ofMinutes(629), defaults))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("roster.pairing.min-layover-gap")
        .hasMessageContaining("PT10H29M")
        .hasMessageContaining("PT10H30M");
  }
}
