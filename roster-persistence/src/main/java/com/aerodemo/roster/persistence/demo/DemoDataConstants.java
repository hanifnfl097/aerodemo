package com.aerodemo.roster.persistence.demo;

import java.time.LocalDate;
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
  public static final int CREW_MEMBERS = 30;
  public static final int COCKPIT_CREW = 12;
  public static final int CABIN_CREW = 18;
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

  private DemoDataConstants() {}

  /** Demo username of a crew member: the employee number in lower case, e.g. ad-1001. */
  public static String crewUsername(String employeeNo) {
    return employeeNo.toLowerCase(java.util.Locale.ROOT);
  }
}
