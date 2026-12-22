package com.aerodemo.roster.persistence.roster;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** PRD 16: the roster period's state machine. */
class PeriodStatusTest {

  @ParameterizedTest(name = "{0} -> {1}: {2}")
  @CsvSource({
    "DRAFT, DRAFT, false",
    "DRAFT, PUBLISHED, true",
    "DRAFT, ARCHIVED, false",
    "PUBLISHED, DRAFT, true",
    "PUBLISHED, PUBLISHED, false",
    "PUBLISHED, ARCHIVED, true",
    "ARCHIVED, DRAFT, false",
    "ARCHIVED, PUBLISHED, false",
    "ARCHIVED, ARCHIVED, false"
  })
  void onlyThePrdTransitionsAreAllowed(PeriodStatus from, PeriodStatus to, boolean allowed) {
    assertThat(from.canMoveTo(to)).isEqualTo(allowed);
  }

  @Test
  void periodFollowsTheMachine() {
    RosterPeriod period =
        new RosterPeriod("2027-02", LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 28));
    UUID by = UUID.randomUUID();
    Instant at = Instant.parse("2027-01-25T00:00:00Z");

    assertThatThrownBy(period::archive).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(period::reopen).isInstanceOf(IllegalStateException.class);
    period.publish(by, at);
    assertThat(period.getStatus()).isEqualTo(PeriodStatus.PUBLISHED);
    assertThat(period.getPublishedAt()).isEqualTo(at);
    assertThat(period.getPublishedBy()).isEqualTo(by);
    assertThatThrownBy(() -> period.publish(by, at)).isInstanceOf(IllegalStateException.class);
    period.reopen();
    assertThat(period.getStatus()).isEqualTo(PeriodStatus.DRAFT);
    assertThat(period.getPublishedAt()).isNull();
    assertThat(period.getPublishedBy()).isNull();
    period.publish(by, at);
    period.archive();
    assertThat(period.getStatus()).isEqualTo(PeriodStatus.ARCHIVED);
    assertThatThrownBy(() -> period.publish(by, at)).isInstanceOf(IllegalStateException.class);
  }
}
