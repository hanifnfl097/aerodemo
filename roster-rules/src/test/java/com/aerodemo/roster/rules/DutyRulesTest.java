package com.aerodemo.roster.rules;

import static com.aerodemo.roster.rules.testing.PairingBuilder.pairing;
import static com.aerodemo.roster.rules.testing.PairingBuilder.roundTrip;
import static com.aerodemo.roster.rules.testing.SnapshotBuilder.snapshot;
import static com.aerodemo.roster.rules.testing.Wib.jan;
import static org.assertj.core.api.Assertions.assertThat;

import com.aerodemo.roster.rules.testing.CrewBuilder;
import com.aerodemo.roster.rules.testing.Engine;
import com.aerodemo.roster.rules.testing.SnapshotBuilder;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** R05 to R08 with the boundary cases of PRD 20. */
class DutyRulesTest {

  private static final Crew CAPTAIN = CrewBuilder.captain("AD-1003").build();
  private static final Crew ATTENDANT = CrewBuilder.attendant("AD-1017").build();

  private static List<Violation> of(String code, List<Violation> violations) {
    return violations.stream().filter(v -> v.code().equals(code)).toList();
  }

  /** One-leg pairing on 5 January (or later via {@code departure}). */
  private static Pairing single(String code, Instant departure, Instant arrival) {
    return pairing(code).leg("CGK", "SUB", departure, arrival).build();
  }

  @Nested
  class R05 {

    /** One duty from 05:00 to the given last arrival: FDP = span + 90 min (cockpit). */
    private Pairing longDay(Instant lastArrival) {
      return pairing("P-FDP")
          .leg("CGK", "SUB", jan(5, 5, 0), jan(5, 11, 0))
          .leg("SUB", "CGK", jan(5, 11, 30), lastArrival)
          .build();
    }

    @Test
    void fourteenHoursPassesAndOneMinuteMoreViolates() {
      assertThat(
              of(
                  "FDP_EXCEEDED",
                  Engine.validate(snapshot().assign(CAPTAIN, longDay(jan(5, 17, 30))).build())))
          .isEmpty();
      var violations = Engine.validate(snapshot().assign(CAPTAIN, longDay(jan(5, 17, 31))).build());
      assertThat(of("FDP_EXCEEDED", violations))
          .singleElement()
          .satisfies(
              v -> {
                assertThat(v.windowStart()).isEqualTo(jan(5, 4, 0));
                assertThat(v.windowEnd()).isEqualTo(jan(5, 18, 1));
                assertThat(v.actual()).isEqualByComparingTo("14.02");
                assertThat(v.message())
                    .isEqualTo(
                        "Duty Kru AD-1003 (AD-1003) pada 5 Jan 2027 berlangsung 14 jam 1 menit"
                            + " (lapor 5 Jan 2027 04:00 WIB, bebas tugas 5 Jan 2027 18:01 WIB),"
                            + " melebihi batas FDP 14 jam (R05).");
              });
    }

    @Test
    void cockpitAndCabinReportOffsetsGiveDifferentResultsForTheSamePairing() {
      Pairing pairing = longDay(jan(5, 17, 30));
      var violations =
          Engine.validate(snapshot().assign(CAPTAIN, pairing).assign(ATTENDANT, pairing).build());
      assertThat(of("FDP_EXCEEDED", violations))
          .singleElement()
          .satisfies(
              v -> {
                assertThat(v.employeeNo()).isEqualTo("AD-1017");
                assertThat(v.actual()).isEqualByComparingTo("14.25");
              });
    }
  }

  @Nested
  class R06 {

    /** First duty released 10:30 on 5 January; the second departs {@code rest} + offset later. */
    private List<Violation> restOf(Crew crew, Duration rest) {
      Pairing first = single("P-A", jan(5, 6, 0), jan(5, 10, 0));
      Duration offset =
          crew.roleGroup() == RoleGroup.COCKPIT ? Duration.ofMinutes(60) : Duration.ofMinutes(75);
      Instant departure = jan(5, 10, 30).plus(rest).plus(offset);
      Pairing second = single("P-B", departure, departure.plus(Duration.ofHours(1)));
      return Engine.validate(snapshot().assign(crew, first, second).build());
    }

    @Test
    void cockpitNineHoursPassesAndEightFiftyNineViolates() {
      assertThat(of("REST_TOO_SHORT", restOf(CAPTAIN, Duration.ofHours(9)))).isEmpty();
      assertThat(of("REST_TOO_SHORT", restOf(CAPTAIN, Duration.ofMinutes(539))))
          .singleElement()
          .satisfies(
              v -> {
                assertThat(v.actual()).isEqualByComparingTo("8.98");
                assertThat(v.limit()).isEqualByComparingTo("9");
                assertThat(v.message()).contains("hanya 8 jam 59 menit").contains("minimum 9 jam");
              });
    }

    @Test
    void cabinEightHoursIsReducedRestAndSevenFiftyNineViolates() {
      var eight = restOf(ATTENDANT, Duration.ofHours(8));
      assertThat(of("REST_TOO_SHORT", eight)).isEmpty();
      assertThat(of("REDUCED_REST_USED", eight)).hasSize(1);

      var short1 = restOf(ATTENDANT, Duration.ofMinutes(479));
      assertThat(of("REST_TOO_SHORT", short1)).hasSize(1);
      assertThat(of("REDUCED_REST_USED", short1)).isEmpty();
    }

    @Test
    void overlappingPairingsAreLeftToR12() {
      Pairing a = single("P-A", jan(5, 6, 0), jan(5, 10, 0));
      Pairing b = single("P-B", jan(5, 9, 0), jan(5, 12, 0));
      List<String> codes = Engine.codes(snapshot().assign(CAPTAIN, a, b).build());
      assertThat(codes).contains("ASSIGNMENT_OVERLAP").doesNotContain("REST_TOO_SHORT");
    }
  }

  @Nested
  class R07 {

    /**
     * Cabin duties A (released 10:30), B after 8 hours of rest (reduced), and C after the given
     * rest following B (released 21:30).
     */
    private List<Violation> afterReduced(Duration restBeforeC) {
      Pairing a = single("P-A", jan(5, 6, 0), jan(5, 10, 0));
      Pairing b = single("P-B", jan(5, 19, 45), jan(5, 21, 0));
      SnapshotBuilder builder = snapshot().assign(ATTENDANT, a, b);
      if (restBeforeC != null) {
        Instant departure = jan(5, 21, 30).plus(restBeforeC).plus(Duration.ofMinutes(75));
        builder.assign(ATTENDANT, single("P-C", departure, departure.plus(Duration.ofHours(1))));
      }
      return Engine.validate(builder.build());
    }

    @Test
    void reducedRestIsAWarningThatNamesTheCompensatoryRest() {
      assertThat(of("REDUCED_REST_USED", afterReduced(Duration.ofHours(10))))
          .singleElement()
          .satisfies(
              v -> {
                assertThat(v.severity()).isEqualTo(Severity.WARNING);
                assertThat(v.message())
                    .contains("istirahat dikurangi 8 jam (standar 9 jam)")
                    .contains("paling sedikit 10 jam");
              });
    }

    @Test
    void compensatoryRestOfTenHoursPassesAndNineFiftyNineViolates() {
      assertThat(of("COMPENSATORY_REST_MISSING", afterReduced(Duration.ofHours(10)))).isEmpty();
      assertThat(of("COMPENSATORY_REST_MISSING", afterReduced(Duration.ofMinutes(599))))
          .singleElement()
          .satisfies(v -> assertThat(v.limit()).isEqualByComparingTo("10"));
    }

    @Test
    void withoutAFollowingDutyThereIsNothingToCompensate() {
      var violations = afterReduced(null);
      assertThat(of("REDUCED_REST_USED", violations)).hasSize(1);
      assertThat(of("COMPENSATORY_REST_MISSING", violations)).isEmpty();
    }

    @Test
    void restOfExactlyNineHoursIsNotReduced() {
      Pairing a = single("P-A", jan(5, 6, 0), jan(5, 10, 0));
      Instant departure = jan(5, 10, 30).plus(Duration.ofHours(9)).plus(Duration.ofMinutes(75));
      Pairing b = single("P-B", departure, departure.plusSeconds(3600));
      assertThat(Engine.codes(snapshot().assign(ATTENDANT, a, b).build()))
          .doesNotContain("REDUCED_REST_USED", "REST_TOO_SHORT");
    }
  }

  @Nested
  class R08 {

    /** Duty days: report 07:00, release 15:15 (legs 08:00-11:00, 11:45-14:45). */
    private Pairing dayAt(int day, Instant departure) {
      return roundTrip("P-D" + day, departure, Duration.ofHours(3));
    }

    private SnapshotBuilder days(int from, int to) {
      SnapshotBuilder builder = snapshot();
      for (int d = from; d <= to; d++) {
        builder.assign(CAPTAIN, dayAt(d, jan(d, 8, 0)));
      }
      return builder;
    }

    /** Days 1 to 7, with day 4 moved so the gap after day 3's release is {@code gap}. */
    private List<Violation> withGapBeforeDay4(Duration gap) {
      SnapshotBuilder builder = snapshot();
      for (int d = 1; d <= 7; d++) {
        Instant departure =
            d == 4 ? jan(3, 15, 15).plus(gap).plus(Duration.ofHours(1)) : jan(d, 8, 0);
        builder.assign(CAPTAIN, dayAt(d, departure));
      }
      return Engine.validate(builder.build());
    }

    @Test
    void freeStretchOfExactly24HoursPasses() {
      assertThat(of("WEEKLY_REST_MISSING", withGapBeforeDay4(Duration.ofHours(24)))).isEmpty();
    }

    @Test
    void freeStretchOf23Hours59Violates() {
      assertThat(of("WEEKLY_REST_MISSING", withGapBeforeDay4(Duration.ofMinutes(1439))))
          .singleElement()
          .satisfies(
              v -> {
                assertThat(v.windowStart()).isEqualTo(jan(1, 0, 0));
                assertThat(v.windowEnd()).isEqualTo(jan(8, 0, 0));
                assertThat(v.actual()).isEqualByComparingTo("23.98");
                assertThat(v.message()).contains("1 Jan 2027 sampai 7 Jan 2027");
              });
    }

    @Test
    void windowsReachingBeyondTheDataAreNotEvaluated() {
      // Six busy days: no full 7-day window lies between the first and last duty dates.
      assertThat(of("WEEKLY_REST_MISSING", Engine.validate(days(1, 6).build()))).isEmpty();
    }

    @Test
    void consecutiveViolatingWindowsMerge() {
      assertThat(of("WEEKLY_REST_MISSING", Engine.validate(days(1, 8).build())))
          .singleElement()
          .satisfies(
              v -> {
                assertThat(v.windowStart()).isEqualTo(jan(1, 0, 0));
                assertThat(v.windowEnd()).isEqualTo(jan(9, 0, 0));
                assertThat(v.pairingIds()).hasSize(8);
              });
    }
  }
}
