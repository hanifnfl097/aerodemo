package com.aerodemo.roster.persistence.demo;

import com.aerodemo.roster.rules.Position;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Counts and scenario anchors of the deterministic demo data (PRD 19). Tests read these constants
 * instead of retyping numbers.
 */
public final class DemoDataConstants {

  public static final long RANDOM_SEED = 20270101L;

  public static final String BASE_IATA = "CGK";
  public static final String AIRCRAFT_TYPE_CODE = "A320";
  public static final LocalDate DEFAULT_QUALIFICATION_FROM = LocalDate.of(2020, 1, 1);

  public static final int AIRPORTS = 9;
  public static final int AIRCRAFT_TYPES = 1;
  public static final int COMPLEMENT_ROWS = 4;

  /** PRD 19 crew AD-1001 to AD-1030; random leave and initial assignments only use these. */
  public static final int CORE_CREW = 30;

  /**
   * Reserve crew from AD-1031 (M6, ADR 0002): no initial assignments and no random leave, so the
   * seed's starting state stays as PRD 19 describes, yet the solver has enough crew to fill every
   * pairing except T7. Drawn from their own random stream, so the core data does not move.
   *
   * <p>Sized with an 8-thread, 120 s solve: 4 pursers, 1 captain, 2 first officers and 8 flight
   * attendants were the least that left only T7 open; one more of each cockpit position and two
   * more flight attendants give the margin a shorter run needs.
   */
  public static final List<Position> RESERVE_POSITIONS =
      java.util.stream.Stream.of(
              java.util.Collections.nCopies(4, Position.PURSER),
              java.util.Collections.nCopies(2, Position.CAPTAIN),
              java.util.Collections.nCopies(3, Position.FIRST_OFFICER),
              java.util.Collections.nCopies(10, Position.FLIGHT_ATTENDANT))
          .flatMap(List::stream)
          .toList();

  public static final long RESERVE_RANDOM_SEED = 20270131L;

  public static final int CREW_MEMBERS = CORE_CREW + RESERVE_POSITIONS.size();
  public static final int COCKPIT_CREW =
      12
          + (int)
              RESERVE_POSITIONS.stream()
                  .filter(p -> p == Position.CAPTAIN || p == Position.FIRST_OFFICER)
                  .count();
  public static final int CABIN_CREW = CREW_MEMBERS - COCKPIT_CREW;
  public static final int QUALIFICATIONS = CREW_MEMBERS;

  /** Cockpit: LICENSE, MEDICAL, RECURRENT_TRAINING. Cabin: MEDICAL, SEP_TRAINING. */
  public static final int CREDENTIALS = COCKPIT_CREW * 3 + CABIN_CREW * 2;

  public static final int RANDOM_ANNUAL_LEAVES = 4;
  public static final int ABSENCES = RANDOM_ANNUAL_LEAVES + 1;
  public static final int STAFF_ACCOUNTS = 3;
  public static final int USERS = STAFF_ACCOUNTS + CREW_MEMBERS;

  public static final String ADMIN_USERNAME = "admin";
  public static final String SCHEDULER1_USERNAME = "scheduler1";
  public static final String SCHEDULER2_USERNAME = "scheduler2";

  /** Window of random credential expiry dates for non-scenario crew. */
  public static final LocalDate CREDENTIAL_EXPIRY_FROM = LocalDate.of(2027, 6, 1);

  public static final LocalDate CREDENTIAL_EXPIRY_TO = LocalDate.of(2028, 6, 30);

  /**
   * Validity term of a seeded credential, counted back from its end. Two years, so even the
   * earliest expiry (June 2027) was already valid before period 2027-01 starts; with one year
   * credentials ending after January 2028 would only start during the period and fail R10.
   */
  public static final java.time.Period CREDENTIAL_TERM = java.time.Period.ofYears(2);

  /** T3: medical valid until 20 January 2027. */
  public static final String T3_CREW = "AD-1007";

  public static final LocalDate T3_MEDICAL_VALID_UNTIL = LocalDate.of(2027, 1, 20);

  /** T4: annual leave 12 to 14 January 2027. */
  public static final String T4_CREW = "AD-1009";

  public static final LocalDate T4_LEAVE_START = LocalDate.of(2027, 1, 12);
  public static final LocalDate T4_LEAVE_END = LocalDate.of(2027, 1, 14);

  /** T5: A320 rating valid only from 10 January 2027. */
  public static final String T5_CREW = "AD-1010";

  public static final LocalDate T5_QUALIFICATION_FROM = LocalDate.of(2027, 1, 10);

  /** Crew reserved for golden scenarios T1 to T8; random leave never lands on them. */
  public static final Set<String> SCENARIO_CREW =
      Set.of("AD-1001", "AD-1003", "AD-1007", "AD-1009", "AD-1010", "AD-1015", "AD-1017");

  public static final String T1_CREW = "AD-1003";
  public static final String T2_CREW = "AD-1017";
  public static final String T6_CREW = "AD-1001";
  public static final String T8_CREW = "AD-1015";

  // ---- stage 2: roster period, flights and pairings (M2) ----

  /** Wall-clock zone of every seeded schedule time; PRD 19 writes its scenarios in WIB. */
  public static final ZoneId SEED_ZONE = ZoneId.of("Asia/Jakarta");

  public static final int PERIODS = 1;
  public static final String PERIOD_NAME = "2027-01";
  public static final LocalDate PERIOD_START = LocalDate.of(2027, 1, 1);
  public static final LocalDate PERIOD_END = LocalDate.of(2027, 1, 31);

  /**
   * Fictional block times between the base and each destination, the same in both directions
   * (decided with the project owner on 2026-12-21; ADR 0002). CGK-DPS 2h comes from T7 and CGK-KNO
   * 2h45 makes the T1 round trip exactly 5h30. The list order is the order random picks use.
   */
  public static final List<String> DESTINATIONS =
      List.of("SUB", "JOG", "PLM", "PDG", "DPS", "BPN", "UPG", "KNO");

  public static final Map<String, Duration> BLOCK_TIMES =
      Map.of(
          "SUB", Duration.ofMinutes(90),
          "JOG", Duration.ofMinutes(75),
          "PLM", Duration.ofMinutes(65),
          "PDG", Duration.ofMinutes(115),
          "DPS", Duration.ofMinutes(120),
          "BPN", Duration.ofMinutes(135),
          "UPG", Duration.ofMinutes(150),
          "KNO", Duration.ofMinutes(165));

  /** Ground time at an outstation between two legs of one regular duty. */
  public static final Duration OUTSTATION_TURNAROUND = Duration.ofMinutes(45);

  /** Regular legs depart between these WIB times (PRD 19). */
  public static final LocalTime EARLIEST_REGULAR_DEPARTURE = LocalTime.of(5, 0);

  public static final LocalTime LATEST_REGULAR_DEPARTURE = LocalTime.of(20, 0);

  /**
   * Smallest gap between the two legs of an overnight pairing. Seed design, not a rule limit: it is
   * above {@code roster.pairing.min-layover-gap} (10h30) so cabin crew get the standard 9 hours of
   * rest after report and release offsets, and no initial assignment uses reduced rest.
   */
  public static final Duration OVERNIGHT_MIN_GAP = Duration.ofMinutes(645);

  public static final int DAY_TRIP_PAIRINGS = 20;
  public static final int OVERNIGHT_PAIRINGS = 12;
  public static final int THREE_DAY_PAIRINGS = 4;
  public static final int REGULAR_PAIRINGS =
      DAY_TRIP_PAIRINGS + OVERNIGHT_PAIRINGS + THREE_DAY_PAIRINGS;

  /** Day trips and overnights fly two legs, three-day pairings four. */
  public static final int REGULAR_FLIGHTS =
      DAY_TRIP_PAIRINGS * 2 + OVERNIGHT_PAIRINGS * 2 + THREE_DAY_PAIRINGS * 4;

  /** Codes of the golden-scenario pairings (PRD 19), in seeding order. */
  public static final List<String> SCENARIO_PAIRING_CODES =
      List.of(
          "P2701-T1-1",
          "P2701-T1-2",
          "P2701-T1-3",
          "P2701-T1-4",
          "P2701-T1-5",
          "P2701-T1-6",
          "P2701-T2-A",
          "P2701-T2-B",
          "P2701-T2-C",
          "P2701-T3-A",
          "P2701-T3-B",
          "P2701-T4-1",
          "P2701-T5-1",
          "P2701-T6-A",
          "P2701-T6-B",
          "P2701-T7-1",
          "P2701-T8-1",
          "P2701-T8-2",
          "P2701-T8-3",
          "P2701-T8-4",
          "P2701-T8-5",
          "P2701-T8-6",
          "P2701-T8-7");

  public static final int SCENARIO_PAIRINGS = SCENARIO_PAIRING_CODES.size();

  /** T7 flies four legs; every other scenario pairing is a two-leg round trip. */
  public static final int SCENARIO_FLIGHTS = (SCENARIO_PAIRINGS - 1) * 2 + 4;

  public static final int PAIRINGS = REGULAR_PAIRINGS + SCENARIO_PAIRINGS;
  public static final int FLIGHTS = REGULAR_FLIGHTS + SCENARIO_FLIGHTS;

  // ---- stage 3: initial assignments (M3) ----

  /** Regular pairing code by 1-based index, in start order. */
  public static final String REGULAR_CODE_FORMAT = "P2701-%03d";

  /** PRD 19: regular pairings whose 0-based index mod 5 is 0, 1 or 2 are filled completely. */
  public static boolean filledAtStart(int regularIndex) {
    return regularIndex % 5 <= 2;
  }

  public static final int FILLED_REGULAR_PAIRINGS =
      (int) java.util.stream.IntStream.range(0, REGULAR_PAIRINGS).filter(i -> i % 5 <= 2).count();

  /** Seats of the A320 complement: 1 + 1 + 1 + 3. */
  public static final int SEATS_PER_PAIRING = 6;

  public static final int REGULAR_ASSIGNMENTS = FILLED_REGULAR_PAIRINGS * SEATS_PER_PAIRING;

  /** One stored assignment of a golden scenario's set-up (PRD 19 "Penyiapan"). */
  public record ScenarioAssignment(String pairingCode, String employeeNo, Position position) {}

  /**
   * Set-up assignments of T1, T2, T6 and T8. The pairings under test (T1-6, T2-B, T3, T4, T5, T6-B,
   * T7, T8-7) stay open so the scenarios can assign them.
   */
  public static final List<ScenarioAssignment> SCENARIO_ASSIGNMENTS =
      List.of(
          new ScenarioAssignment("P2701-T1-1", T1_CREW, Position.CAPTAIN),
          new ScenarioAssignment("P2701-T1-2", T1_CREW, Position.CAPTAIN),
          new ScenarioAssignment("P2701-T1-3", T1_CREW, Position.CAPTAIN),
          new ScenarioAssignment("P2701-T1-4", T1_CREW, Position.CAPTAIN),
          new ScenarioAssignment("P2701-T1-5", T1_CREW, Position.CAPTAIN),
          new ScenarioAssignment("P2701-T2-A", T2_CREW, Position.FLIGHT_ATTENDANT),
          new ScenarioAssignment("P2701-T2-C", T2_CREW, Position.FLIGHT_ATTENDANT),
          new ScenarioAssignment("P2701-T6-A", T6_CREW, Position.CAPTAIN),
          new ScenarioAssignment("P2701-T8-1", T8_CREW, Position.PURSER),
          new ScenarioAssignment("P2701-T8-2", T8_CREW, Position.PURSER),
          new ScenarioAssignment("P2701-T8-3", T8_CREW, Position.PURSER),
          new ScenarioAssignment("P2701-T8-4", T8_CREW, Position.PURSER),
          new ScenarioAssignment("P2701-T8-5", T8_CREW, Position.PURSER),
          new ScenarioAssignment("P2701-T8-6", T8_CREW, Position.PURSER));

  public static final int SCENARIO_ASSIGNMENTS_COUNT = SCENARIO_ASSIGNMENTS.size();

  public static final int ASSIGNMENTS = REGULAR_ASSIGNMENTS + SCENARIO_ASSIGNMENTS_COUNT;

  /** Flight numbers run AD101, AD102, ... in pairing code order. */
  public static final int FIRST_FLIGHT_NUMBER = 101;

  private DemoDataConstants() {}

  /** Demo username of a crew member: the employee number in lower case, e.g. ad-1001. */
  public static String crewUsername(String employeeNo) {
    return employeeNo.toLowerCase(java.util.Locale.ROOT);
  }
}
