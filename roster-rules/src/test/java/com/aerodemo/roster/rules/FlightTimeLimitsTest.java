package com.aerodemo.roster.rules;

import static com.aerodemo.roster.rules.testing.PairingBuilder.pairing;
import static com.aerodemo.roster.rules.testing.Wib.jan;
import static org.assertj.core.api.Assertions.assertThat;

import com.aerodemo.roster.rules.testing.CrewBuilder;
import com.aerodemo.roster.rules.testing.TestRules;
import com.aerodemo.roster.rules.testing.Wib;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class FlightTimeLimitsTest {

  private final Crew captain =
      CrewBuilder.captain("AD-1003").baseline(2027, Duration.ofHours(100)).build();
  private final List<Leg> legs =
      pairing("P")
          .leg("CGK", "SUB", jan(19, 22, 0), jan(20, 1, 0))
          .leg("SUB", "CGK", jan(13, 8, 0), jan(13, 10, 0))
          .build()
          .legs();

  @Test
  void measuresTheFourWindowsTheRulesUse() {
    var usage =
        FlightTimeLimits.at(
            captain, legs, TestRules.defaults(), Wib.ZONE, Wib.startOf(LocalDate.of(2027, 1, 20)));
    assertThat(usage)
        .extracting(FlightTimeLimits.Usage::code)
        .containsExactly(
            "FLIGHT_TIME_24H", "FLIGHT_TIME_7D", "FLIGHT_TIME_MONTH", "FLIGHT_TIME_YEAR");
    // Rolling windows cut the evening leg at midnight; month and year count it whole.
    assertThat(usage.get(0).used()).isEqualTo(Duration.ofHours(2));
    assertThat(usage.get(1).used()).isEqualTo(Duration.ofHours(4));
    assertThat(usage.get(2).used()).isEqualTo(Duration.ofHours(5));
    assertThat(usage.get(2).windowStart()).isEqualTo(jan(1, 0, 0));
    assertThat(usage.get(3).used()).isEqualTo(Duration.ofHours(105));
    assertThat(usage.get(3).remaining()).isEqualTo(Duration.ofHours(945));
  }

  @Test
  void calendarWeekModeUsesTheWeekHoldingTheEnd() {
    var usage =
        FlightTimeLimits.at(
            captain,
            legs,
            TestRules.withWeekMode(WeekMode.CALENDAR_WEEK),
            Wib.ZONE,
            Wib.startOf(LocalDate.of(2027, 1, 20)));
    // 19 January 2027 is a Tuesday: its week starts Monday the 18th.
    assertThat(usage.get(1).windowStart()).isEqualTo(jan(18, 0, 0));
    assertThat(usage.get(1).used()).isEqualTo(Duration.ofHours(3));
  }

  @Test
  void cabinCrewHasNoFlightTimeLimits() {
    assertThat(
            FlightTimeLimits.at(
                CrewBuilder.attendant("AD-1017").build(),
                legs,
                TestRules.defaults(),
                Wib.ZONE,
                jan(20, 0, 0)))
        .isEmpty();
  }
}
