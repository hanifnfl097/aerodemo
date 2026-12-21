package com.aerodemo.roster.rules;

import static com.aerodemo.roster.rules.testing.PairingBuilder.pairing;
import static com.aerodemo.roster.rules.testing.PairingBuilder.roundTrip;
import static com.aerodemo.roster.rules.testing.SnapshotBuilder.snapshot;
import static com.aerodemo.roster.rules.testing.Wib.jan;
import static org.assertj.core.api.Assertions.assertThat;

import com.aerodemo.roster.rules.testing.CrewBuilder;
import com.aerodemo.roster.rules.testing.Engine;
import com.aerodemo.roster.rules.testing.TestRules;
import com.aerodemo.roster.rules.testing.Wib;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** R01 to R04 with the boundary cases of PRD 20. */
class FlightTimeRulesTest {

  private static final Crew CAPTAIN = CrewBuilder.captain("AD-1003").named("Budi Santoso").build();
  private static final Crew ATTENDANT = CrewBuilder.attendant("AD-1017").build();

  private static List<Violation> of(String code, List<Violation> violations) {
    return violations.stream().filter(v -> v.code().equals(code)).toList();
  }

  /** One duty on a January day: two legs of {@code each} with a 45-minute turnaround from 06:00. */
  private static Pairing day(String code, int day, Duration each) {
    return roundTrip(code, jan(day, 6, 0), each);
  }

  @Nested
  class R01 {

    /** Legs 06:00-10:30 and 11:15 + the given block: 4h30 plus the second leg in 24 hours. */
    private Pairing twoLegs(Duration second) {
      return pairing("P-R01")
          .leg("CGK", "SUB", jan(5, 6, 0), jan(5, 10, 30))
          .leg("SUB", "CGK", jan(5, 11, 15), jan(5, 11, 15).plus(second))
          .build();
    }

    @Test
    void exactlyNineHoursPasses() {
      var violations =
          Engine.validate(snapshot().assign(CAPTAIN, twoLegs(Duration.ofMinutes(270))).build());
      assertThat(of("FLIGHT_TIME_24H_EXCEEDED", violations)).isEmpty();
    }

    @Test
    void nineHoursAndOneMinuteViolates() {
      var violations =
          Engine.validate(snapshot().assign(CAPTAIN, twoLegs(Duration.ofMinutes(271))).build());
      var r01 = of("FLIGHT_TIME_24H_EXCEEDED", violations);
      assertThat(r01).hasSize(1);
      assertThat(r01.getFirst().actual()).isEqualByComparingTo(new BigDecimal("9.02"));
      assertThat(r01.getFirst().limit()).isEqualByComparingTo("9");
      assertThat(r01.getFirst().unit()).isEqualTo("HOURS");
      assertThat(r01.getFirst().ruleId()).isEqualTo("R01");
    }

    @Test
    void overlappingViolatingWindowsMergeIntoTheWorstOne() {
      // Four legs of 2h30 within 22 hours (PRD 10 example): 10 hours; many candidate windows
      // overlap and exceed 9 hours, yet there is one occurrence.
      Pairing first =
          pairing("P-R01-A")
              .leg("CGK", "SUB", jan(5, 6, 0), jan(5, 8, 30))
              .leg("SUB", "CGK", jan(5, 9, 15), jan(5, 11, 45))
              .build();
      Pairing second =
          pairing("P-R01-B")
              .leg("CGK", "SUB", jan(5, 23, 0), jan(6, 1, 30))
              .leg("SUB", "CGK", jan(6, 2, 15), jan(6, 4, 45))
              .build();
      var r01 =
          of(
              "FLIGHT_TIME_24H_EXCEEDED",
              Engine.validate(snapshot().assign(CAPTAIN, first, second).build()));
      assertThat(r01).hasSize(1);
      assertThat(r01.getFirst().actual()).isEqualByComparingTo("10");
      assertThat(r01.getFirst().pairingIds()).containsExactly(first.id(), second.id());
    }

    @Test
    void cabinCrewIsNotEvaluated() {
      var violations =
          Engine.validate(snapshot().assign(ATTENDANT, twoLegs(Duration.ofHours(6))).build());
      assertThat(of("FLIGHT_TIME_24H_EXCEEDED", violations)).isEmpty();
    }
  }

  @Nested
  class R02 {

    /** Four days of two legs, the last leg on day four shortened or lengthened by {@code delta}. */
    private Crew fourDays(SnapshotBuilderHolder holder, Duration each, Duration lastDelta) {
      for (int d = 0; d < 3; d++) {
        holder.builder.assign(CAPTAIN, day("P-R02-" + d, 4 + d, each));
      }
      holder.builder.assign(
          CAPTAIN,
          pairing("P-R02-3")
              .leg("CGK", "SUB", jan(7, 6, 0), jan(7, 6, 0).plus(each))
              .leg(
                  "SUB",
                  "CGK",
                  jan(7, 6, 45).plus(each),
                  jan(7, 6, 45).plus(each).plus(each).plus(lastDelta))
              .build());
      return CAPTAIN;
    }

    private List<Violation> run(Duration each, Duration lastDelta) {
      SnapshotBuilderHolder holder = new SnapshotBuilderHolder();
      fourDays(holder, each, lastDelta);
      return Engine.validate(holder.builder.build());
    }

    @Test
    void rollingThirtyHoursPassesWithAWarning() {
      // 4 x 7h30 = 30 hours: within the limit, above 90 percent of it.
      var violations = run(Duration.ofMinutes(225), Duration.ZERO);
      assertThat(of("FLIGHT_TIME_7D_EXCEEDED", violations)).isEmpty();
      assertThat(of("LIMIT_NEARLY_REACHED", violations))
          .singleElement()
          .satisfies(v -> assertThat(v.params()).containsEntry("ruleId", "R02"));
    }

    @Test
    void rollingThirtyHoursAndOneMinuteViolatesWithoutAlsoWarning() {
      var violations = run(Duration.ofMinutes(225), Duration.ofMinutes(1));
      assertThat(of("FLIGHT_TIME_7D_EXCEEDED", violations))
          .singleElement()
          .satisfies(
              v -> {
                assertThat(v.actual()).isEqualByComparingTo("30.02");
                assertThat(v.limit()).isEqualByComparingTo("30");
                assertThat(v.message()).contains("7 hari berurutan");
              });
      assertThat(of("LIMIT_NEARLY_REACHED", violations)).isEmpty();
    }

    @Test
    void twentySevenHoursAndOneMinuteWarnsButExactlyTwentySevenDoesNot() {
      // 4 x 6h45 = 27 hours = 90 percent of 30.
      assertThat(
              of(
                  "LIMIT_NEARLY_REACHED",
                  run(Duration.ofMinutes(202).plusSeconds(30), Duration.ZERO)))
          .isEmpty();
      assertThat(
              of(
                  "LIMIT_NEARLY_REACHED",
                  run(Duration.ofMinutes(202).plusSeconds(30), Duration.ofMinutes(1))))
          .singleElement()
          .satisfies(v -> assertThat(v.message()).contains("(90 persen)"));
    }

    /** Week of Monday 4 to Sunday 10 January 2027 with 29h30 before Sunday evening. */
    private SnapshotBuilderHolder week() {
      SnapshotBuilderHolder holder = new SnapshotBuilderHolder();
      for (int d = 4; d <= 8; d++) {
        holder.builder.assign(CAPTAIN, day("P-W-" + d, d, Duration.ofMinutes(165)));
      }
      holder.builder.assign(CAPTAIN, day("P-W-9", 9, Duration.ofHours(1)));
      return holder;
    }

    @Test
    void calendarWeekCountsASundayNightLegInThatWeek() {
      SnapshotBuilderHolder holder = week();
      holder.builder.assign(
          CAPTAIN, pairing("P-W-SUN").leg("CGK", "SUB", jan(10, 23, 30), jan(11, 0, 30)).build());
      var violations =
          Engine.validate(holder.builder.build(), TestRules.withWeekMode(WeekMode.CALENDAR_WEEK));
      assertThat(of("FLIGHT_TIME_7D_EXCEEDED", violations))
          .singleElement()
          .satisfies(
              v -> {
                assertThat(v.windowStart()).isEqualTo(jan(4, 0, 0));
                assertThat(v.windowEnd()).isEqualTo(jan(11, 0, 0));
                assertThat(v.actual()).isEqualByComparingTo("30.5");
                assertThat(v.message()).contains("satu minggu kalender");
              });
    }

    @Test
    void calendarWeekCountsAMondayLegInTheNextWeek() {
      SnapshotBuilderHolder holder = week();
      holder.builder.assign(
          CAPTAIN, pairing("P-W-MON").leg("CGK", "SUB", jan(11, 0, 30), jan(11, 1, 30)).build());
      var violations =
          Engine.validate(holder.builder.build(), TestRules.withWeekMode(WeekMode.CALENDAR_WEEK));
      assertThat(of("FLIGHT_TIME_7D_EXCEEDED", violations)).isEmpty();
      assertThat(of("LIMIT_NEARLY_REACHED", violations))
          .singleElement()
          .satisfies(v -> assertThat(v.actual()).isEqualByComparingTo("29.5"));
    }
  }

  @Nested
  class R03 {

    @Test
    void legDepartingOnTheLastEveningCountsForThatMonth() {
      // Limit lowered to 2 hours so a few legs show the month boundary.
      Pairing lastEvening =
          pairing("P-JAN-31")
              .leg("CGK", "KNO", jan(31, 23, 30), jan(31, 23, 30).plus(Duration.ofHours(2)))
              .build();
      Pairing early = pairing("P-JAN-05").leg("CGK", "SUB", jan(5, 8, 0), jan(5, 9, 0)).build();
      var violations =
          Engine.validate(
              snapshot().assign(CAPTAIN, lastEvening, early).build(),
              TestRules.withMonthLimit(Duration.ofHours(2)));
      assertThat(of("FLIGHT_TIME_MONTH_EXCEEDED", violations))
          .singleElement()
          .satisfies(
              v -> {
                assertThat(v.windowStart()).isEqualTo(jan(1, 0, 0));
                assertThat(v.windowEnd()).isEqualTo(Wib.startOf(LocalDate.of(2027, 2, 1)));
                assertThat(v.actual()).isEqualByComparingTo("3");
                assertThat(v.message()).contains("Januari 2027");
              });
    }

    @Test
    void pairingsOfTwoRosterPeriodsInOneMonthAddUp() {
      // The engine does not know periods: two pairings from different periods in January count
      // together.
      Pairing a = pairing("P2701-A").leg("CGK", "SUB", jan(10, 8, 0), jan(10, 9, 30)).build();
      Pairing b = pairing("P2702-B").leg("CGK", "SUB", jan(20, 8, 0), jan(20, 9, 0)).build();
      var violations =
          Engine.validate(
              snapshot().assign(CAPTAIN, a, b).build(),
              TestRules.withMonthLimit(Duration.ofHours(2)));
      assertThat(of("FLIGHT_TIME_MONTH_EXCEEDED", violations))
          .singleElement()
          .satisfies(v -> assertThat(v.pairingIds()).containsExactly(a.id(), b.id()));
    }

    @Test
    void cabinCrewIsNotEvaluated() {
      Pairing long1 = pairing("P-C").leg("CGK", "SUB", jan(10, 8, 0), jan(10, 12, 0)).build();
      var violations =
          Engine.validate(
              snapshot().assign(ATTENDANT, long1).build(),
              TestRules.withMonthLimit(Duration.ofHours(2)));
      assertThat(of("FLIGHT_TIME_MONTH_EXCEEDED", violations)).isEmpty();
    }
  }

  @Nested
  class R04 {

    private List<Violation> withBaseline(int year, Duration baseline, Duration flown) {
      Crew crew = CrewBuilder.captain("AD-1004").baseline(year, baseline).build();
      Pairing p =
          pairing("P-Y").leg("CGK", "SUB", jan(12, 8, 0), jan(12, 8, 0).plus(flown)).build();
      return Engine.validate(snapshot().assign(crew, p).build());
    }

    @Test
    void baselineIsAddedAndExactly1050HoursPasses() {
      var violations = withBaseline(2027, Duration.ofHours(1048), Duration.ofHours(2));
      assertThat(of("FLIGHT_TIME_YEAR_EXCEEDED", violations)).isEmpty();
      assertThat(of("LIMIT_NEARLY_REACHED", violations))
          .singleElement()
          .satisfies(v -> assertThat(v.actual()).isEqualByComparingTo("1050"));
    }

    @Test
    void oneMinuteOver1050HoursViolates() {
      var violations =
          withBaseline(2027, Duration.ofHours(1048), Duration.ofHours(2).plusMinutes(1));
      assertThat(of("FLIGHT_TIME_YEAR_EXCEEDED", violations))
          .singleElement()
          .satisfies(
              v -> {
                assertThat(v.limit()).isEqualByComparingTo("1050");
                assertThat(v.message()).contains("tahun 2027").contains("termasuk 1048 jam");
              });
    }

    @Test
    void baselineOfAnotherYearIsIgnored() {
      var violations = withBaseline(2026, Duration.ofHours(1049), Duration.ofHours(2));
      assertThat(of("FLIGHT_TIME_YEAR_EXCEEDED", violations)).isEmpty();
      assertThat(of("LIMIT_NEARLY_REACHED", violations)).isEmpty();
    }
  }

  /** Mutable holder so nested helpers can keep adding to one snapshot. */
  private static final class SnapshotBuilderHolder {
    final com.aerodemo.roster.rules.testing.SnapshotBuilder builder = snapshot();
  }
}
