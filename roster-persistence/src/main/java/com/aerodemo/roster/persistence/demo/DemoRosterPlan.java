package com.aerodemo.roster.persistence.demo;

import static com.aerodemo.roster.persistence.demo.DemoDataConstants.*;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * Schedule of the demo period 2027-01 (PRD 19), built in memory before anything is stored. Every
 * time is a WIB wall-clock time; the seeder converts them to instants.
 *
 * <p>Regular pairings come from the shared seeded {@link Random}. Scenario pairings are fixed: they
 * are the "Penyiapan" column of the T1 to T8 table, with report 60 (cockpit) or 75 (cabin) minutes
 * before the first departure and release 30 minutes after the last arrival (PRD 10).
 */
final class DemoRosterPlan {

  record LegPlan(
      String origin,
      String destination,
      int dutyNo,
      LocalDateTime departure,
      LocalDateTime arrival) {}

  record PairingPlan(String code, List<LegPlan> legs) {
    LocalDateTime start() {
      return legs.getFirst().departure();
    }
  }

  private static final int QUARTER = 15;

  private DemoRosterPlan() {}

  /** Regular pairings first, ordered by start and coded P2701-001..., then scenario pairings. */
  static List<PairingPlan> build(Random random) {
    List<List<LegPlan>> regular = new ArrayList<>();
    for (int i = 0; i < DAY_TRIP_PAIRINGS; i++) {
      regular.add(dayTrip(random));
    }
    for (int i = 0; i < OVERNIGHT_PAIRINGS; i++) {
      regular.add(overnight(random));
    }
    for (int i = 0; i < THREE_DAY_PAIRINGS; i++) {
      regular.add(threeDay(random));
    }
    regular.sort(
        Comparator.comparing((List<LegPlan> legs) -> legs.getFirst().departure())
            .thenComparing(legs -> legs.getFirst().destination()));

    List<PairingPlan> plans = new ArrayList<>();
    for (int i = 0; i < regular.size(); i++) {
      plans.add(new PairingPlan(String.format("P2701-%03d", i + 1), regular.get(i)));
    }
    plans.addAll(scenarios());
    return List.copyOf(plans);
  }

  /** CGK to a destination and back the same day, leaving between 05:00 and 14:00. */
  private static List<LegPlan> dayTrip(Random random) {
    int day = 1 + random.nextInt(31);
    String destination = pick(random);
    LocalDateTime departure = at(day, LocalTime.of(5, 0)).plusMinutes(quarters(random, 0, 36));
    LegPlan out = leg(BASE_IATA, destination, 1, departure);
    return List.of(out, leg(destination, BASE_IATA, 1, out.arrival().plus(OUTSTATION_TURNAROUND)));
  }

  /**
   * Out in the evening (15:00 to 20:00), back next morning after at least {@code
   * OVERNIGHT_MIN_GAP}: long enough that the layover is full rest for cockpit and cabin crew.
   */
  private static List<LegPlan> overnight(Random random) {
    int day = 1 + random.nextInt(30);
    String destination = pick(random);
    LocalDateTime departure = at(day, LocalTime.of(15, 0)).plusMinutes(quarters(random, 0, 20));
    LegPlan out = leg(BASE_IATA, destination, 1, departure);
    LocalDateTime earliest =
        later(out.arrival().plus(OVERNIGHT_MIN_GAP), at(day + 1, LocalTime.of(5, 0)));
    LocalDateTime back = roundUpToQuarter(earliest).plusMinutes(quarters(random, 0, 12));
    return List.of(out, leg(destination, BASE_IATA, 2, back));
  }

  /**
   * Day 1 CGK-X; day 2 X-CGK-Y; day 3 Y-CGK. Each morning duty starts 07:00 to 10:00, so every gap
   * between duties is well above ten hours.
   */
  private static List<LegPlan> threeDay(Random random) {
    int day = 1 + random.nextInt(29);
    String first = pick(random);
    String second;
    do {
      second = pick(random);
    } while (second.equals(first));
    LegPlan d1 =
        leg(BASE_IATA, first, 1, at(day, LocalTime.of(7, 0)).plusMinutes(quarters(random, 0, 20)));
    LegPlan d2a =
        leg(
            first,
            BASE_IATA,
            2,
            at(day + 1, LocalTime.of(7, 0)).plusMinutes(quarters(random, 0, 12)));
    LegPlan d2b = leg(BASE_IATA, second, 2, d2a.arrival().plus(OUTSTATION_TURNAROUND));
    LegPlan d3 =
        leg(
            second,
            BASE_IATA,
            3,
            at(day + 2, LocalTime.of(7, 0)).plusMinutes(quarters(random, 0, 12)));
    return List.of(d1, d2a, d2b, d3);
  }

  /** The 23 golden-scenario pairings of PRD 19, codes as in {@code SCENARIO_PAIRING_CODES}. */
  private static List<PairingPlan> scenarios() {
    List<PairingPlan> plans = new ArrayList<>();
    // T1, AD-1003: five round trips 4-8 Jan, report 06:00, 5h30 flying each; T1-6 on 9 Jan, 4h.
    for (int day = 4; day <= 8; day++) {
      plans.add(roundTrip("P2701-T1-" + (day - 3), "KNO", day, 7, 0, 10, 30));
    }
    plans.add(roundTrip("P2701-T1-6", "DPS", 9, 7, 0, 9, 45));
    // T2, AD-1017 (cabin): A released 22:00 on 6 Jan; B report 06:15, release 17:00 on 7 Jan;
    // C report 02:00 on 8 Jan.
    plans.add(roundTrip("P2701-T2-A", "SUB", 6, 17, 0, 20, 0));
    plans.add(roundTrip("P2701-T2-B", "KNO", 7, 7, 30, 13, 45));
    plans.add(roundTrip("P2701-T2-C", "JOG", 8, 3, 15, 5, 15));
    // T3, AD-1007: A ends 12 Jan, B ends 22 Jan; medical valid until 20 Jan.
    plans.add(roundTrip("P2701-T3-A", "SUB", 12, 8, 0, 10, 15));
    plans.add(roundTrip("P2701-T3-B", "SUB", 22, 8, 0, 10, 15));
    // T4, AD-1009: on 13 Jan, inside the 12-14 Jan leave.
    plans.add(roundTrip("P2701-T4-1", "PLM", 13, 8, 0, 9, 50));
    // T5, AD-1010: on 6 Jan, before the A320 rating starts on 10 Jan.
    plans.add(roundTrip("P2701-T5-1", "JOG", 6, 8, 0, 10, 0));
    // T6, AD-1001: A 08:00-12:00 and B 10:00-14:00 on 15 Jan overlap.
    plans.add(roundTrip("P2701-T6-A", "JOG", 15, 8, 0, 10, 45));
    plans.add(roundTrip("P2701-T6-B", "JOG", 15, 10, 0, 12, 45));
    // T7: four 2-hour legs CGK-DPS-CGK-DPS-CGK on 18 Jan, 05:00 to 18:15 in one duty.
    plans.add(
        new PairingPlan(
            "P2701-T7-1",
            List.of(
                leg(BASE_IATA, "DPS", 1, at(18, LocalTime.of(5, 0))),
                leg("DPS", BASE_IATA, 1, at(18, LocalTime.of(8, 45))),
                leg(BASE_IATA, "DPS", 1, at(18, LocalTime.of(12, 30))),
                leg("DPS", BASE_IATA, 1, at(18, LocalTime.of(16, 15))))));
    // T8, AD-1015 (cabin): seven round trips 1-7 Jan, report 07:00, release 15:00.
    for (int day = 1; day <= 7; day++) {
      plans.add(roundTrip("P2701-T8-" + day, "UPG", day, 8, 15, 12, 0));
    }
    return plans;
  }

  private static PairingPlan roundTrip(
      String code, String destination, int day, int outH, int outM, int backH, int backM) {
    return new PairingPlan(
        code,
        List.of(
            leg(BASE_IATA, destination, 1, at(day, LocalTime.of(outH, outM))),
            leg(destination, BASE_IATA, 1, at(day, LocalTime.of(backH, backM)))));
  }

  private static LegPlan leg(String origin, String destination, int dutyNo, LocalDateTime dep) {
    String outstation = BASE_IATA.equals(origin) ? destination : origin;
    Duration block = BLOCK_TIMES.get(outstation);
    return new LegPlan(origin, destination, dutyNo, dep, dep.plus(block));
  }

  private static LocalDateTime at(int day, LocalTime time) {
    return LocalDate.of(2027, 1, day).atTime(time);
  }

  private static String pick(Random random) {
    return DESTINATIONS.get(random.nextInt(DESTINATIONS.size()));
  }

  /** A random number of quarter hours between {@code min} and {@code max}, in minutes. */
  private static long quarters(Random random, int min, int max) {
    return (long) (min + random.nextInt(max - min + 1)) * QUARTER;
  }

  private static LocalDateTime later(LocalDateTime a, LocalDateTime b) {
    return a.isAfter(b) ? a : b;
  }

  private static LocalDateTime roundUpToQuarter(LocalDateTime time) {
    int remainder = time.getMinute() % QUARTER;
    LocalDateTime truncated = time.withSecond(0).withNano(0);
    return remainder == 0 ? truncated : truncated.plusMinutes(QUARTER - remainder);
  }
}
