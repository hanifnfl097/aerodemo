package com.aerodemo.roster.api.crew;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.OptionalInt;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Which threshold of PRD 18.2 a credential has reached; -1 stands for none. */
class CredentialReminderServiceTest {

  private static final List<Integer> PRD_THRESHOLDS = List.of(30, 14, 7, 0);

  @ParameterizedTest(name = "{0} days left -> {1}")
  @CsvSource({
    "31, -1", "30, 30", "15, 30", "14, 14", "8, 14", "7, 7", "1, 7", "0, 7", "-1, 0", "-400, 0"
  })
  void nearestThresholdReached(long daysLeft, int expected) {
    OptionalInt threshold = CredentialReminderService.thresholdFor(daysLeft, PRD_THRESHOLDS);

    if (expected < 0) {
      assertThat(threshold).isEmpty();
    } else {
      assertThat(threshold).hasValue(expected);
    }
  }

  @ParameterizedTest
  @CsvSource({"-1", "-30"})
  void withoutZeroAnEndedCredentialIsNotReported(long daysLeft) {
    assertThat(CredentialReminderService.thresholdFor(daysLeft, List.of(30, 14, 7))).isEmpty();
  }
}
