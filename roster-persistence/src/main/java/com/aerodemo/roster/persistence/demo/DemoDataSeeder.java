package com.aerodemo.roster.persistence.demo;

import static com.aerodemo.roster.persistence.demo.DemoDataConstants.*;

import com.aerodemo.roster.persistence.crew.CrewAbsence;
import com.aerodemo.roster.persistence.crew.CrewAbsenceRepository;
import com.aerodemo.roster.persistence.crew.CrewCredential;
import com.aerodemo.roster.persistence.crew.CrewCredentialRepository;
import com.aerodemo.roster.persistence.crew.CrewMember;
import com.aerodemo.roster.persistence.crew.CrewMemberRepository;
import com.aerodemo.roster.persistence.crew.CrewQualification;
import com.aerodemo.roster.persistence.crew.CrewQualificationRepository;
import com.aerodemo.roster.persistence.crew.CrewStatus;
import com.aerodemo.roster.persistence.reference.AircraftType;
import com.aerodemo.roster.persistence.reference.AircraftTypeRepository;
import com.aerodemo.roster.persistence.reference.Airport;
import com.aerodemo.roster.persistence.reference.AirportRepository;
import com.aerodemo.roster.persistence.roster.Flight;
import com.aerodemo.roster.persistence.roster.FlightRepository;
import com.aerodemo.roster.persistence.roster.FlightStatus;
import com.aerodemo.roster.persistence.roster.RosterPairing;
import com.aerodemo.roster.persistence.roster.RosterPairingRepository;
import com.aerodemo.roster.persistence.roster.RosterPeriod;
import com.aerodemo.roster.persistence.roster.RosterPeriodRepository;
import com.aerodemo.roster.persistence.user.UserAccount;
import com.aerodemo.roster.persistence.user.UserAccountRepository;
import com.aerodemo.roster.persistence.user.UserRole;
import com.aerodemo.roster.rules.AbsenceType;
import com.aerodemo.roster.rules.CredentialType;
import com.aerodemo.roster.rules.Position;
import com.aerodemo.roster.rules.RoleGroup;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deterministic, fully fictional demo data (PRD 19). Stage 1 (M1): airports, aircraft type, crew,
 * qualifications, credentials, absences and accounts. Stage 2 (M2): period 2027-01 with 59 pairings
 * and their flights. Initial assignments arrive in M3.
 *
 * <p>All randomness comes from {@code new Random(RANDOM_SEED)} consumed in a fixed order, so two
 * runs produce identical business data. Airport codes are public facts; every name, licence number
 * and schedule is invented.
 */
@Component
@ConditionalOnProperty(prefix = "roster.demo", name = "enabled", havingValue = "true")
public class DemoDataSeeder {

  private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

  private static final List<String> FIRST_NAMES =
      List.of(
          "Adi", "Agus", "Ayu", "Bayu", "Budi", "Citra", "Dewi", "Dian", "Eka", "Fajar", "Fitri",
          "Gita", "Hadi", "Indah", "Joko", "Kartika", "Lestari", "Maya", "Nanda", "Nur", "Putri",
          "Rina", "Rizki", "Sari", "Taufik", "Tri", "Wahyu", "Wulan", "Yudi", "Yuni");

  private static final List<String> LAST_NAMES =
      List.of(
          "Pratama",
          "Saputra",
          "Wijaya",
          "Santoso",
          "Kusuma",
          "Hidayat",
          "Nugroho",
          "Setiawan",
          "Permana",
          "Siregar",
          "Nasution",
          "Halim",
          "Gunawan",
          "Utami",
          "Rahman",
          "Susanto",
          "Purnama",
          "Hakim",
          "Wibowo",
          "Ramadhan");

  private record AirportSeed(String iata, String icao, String name, String city, String zone) {}

  private static final List<AirportSeed> AIRPORT_SEEDS =
      List.of(
          new AirportSeed(
              "CGK", "WIII", "Soekarno-Hatta International Airport", "Tangerang", "Asia/Jakarta"),
          new AirportSeed(
              "SUB", "WARR", "Juanda International Airport", "Surabaya", "Asia/Jakarta"),
          new AirportSeed(
              "DPS",
              "WADD",
              "I Gusti Ngurah Rai International Airport",
              "Denpasar",
              "Asia/Makassar"),
          new AirportSeed(
              "KNO", "WIMM", "Kualanamu International Airport", "Medan", "Asia/Jakarta"),
          new AirportSeed(
              "UPG",
              "WAAA",
              "Sultan Hasanuddin International Airport",
              "Makassar",
              "Asia/Makassar"),
          new AirportSeed(
              "BPN",
              "WALL",
              "Sultan Aji Muhammad Sulaiman Sepinggan Airport",
              "Balikpapan",
              "Asia/Makassar"),
          new AirportSeed(
              "JOG", "WAHH", "Adisutjipto International Airport", "Yogyakarta", "Asia/Jakarta"),
          new AirportSeed(
              "PLM",
              "WIPP",
              "Sultan Mahmud Badaruddin II International Airport",
              "Palembang",
              "Asia/Jakarta"),
          new AirportSeed(
              "PDG", "WIEE", "Minangkabau International Airport", "Padang", "Asia/Jakarta"));

  private static final List<CredentialType> COCKPIT_CREDENTIALS =
      List.of(CredentialType.LICENSE, CredentialType.MEDICAL, CredentialType.RECURRENT_TRAINING);
  private static final List<CredentialType> CABIN_CREDENTIALS =
      List.of(CredentialType.MEDICAL, CredentialType.SEP_TRAINING);

  private final AirportRepository airports;
  private final AircraftTypeRepository aircraftTypes;
  private final CrewMemberRepository crewMembers;
  private final CrewQualificationRepository qualifications;
  private final CrewCredentialRepository credentials;
  private final CrewAbsenceRepository absences;
  private final UserAccountRepository users;
  private final RosterPeriodRepository periods;
  private final FlightRepository flights;
  private final RosterPairingRepository pairings;
  private final PasswordHasher passwordHasher;
  private final DemoDataProperties properties;

  public DemoDataSeeder(
      AirportRepository airports,
      AircraftTypeRepository aircraftTypes,
      CrewMemberRepository crewMembers,
      CrewQualificationRepository qualifications,
      CrewCredentialRepository credentials,
      CrewAbsenceRepository absences,
      UserAccountRepository users,
      RosterPeriodRepository periods,
      FlightRepository flights,
      RosterPairingRepository pairings,
      PasswordHasher passwordHasher,
      DemoDataProperties properties) {
    this.airports = airports;
    this.aircraftTypes = aircraftTypes;
    this.crewMembers = crewMembers;
    this.qualifications = qualifications;
    this.credentials = credentials;
    this.absences = absences;
    this.users = users;
    this.periods = periods;
    this.flights = flights;
    this.pairings = pairings;
    this.passwordHasher = passwordHasher;
    this.properties = properties;
  }

  /** Seeds only when no crew exists yet. Returns true when data was written. */
  @Transactional
  public boolean seedIfEmpty() {
    if (crewMembers.count() > 0) {
      log.info("Demo data not seeded: crew_members already holds data");
      return false;
    }
    seed();
    return true;
  }

  /** Writes the full stage-1 data set into an empty database. */
  @Transactional
  public void seed() {
    String password = properties.password();
    if (password == null || password.isBlank()) {
      throw new IllegalStateException(
          "roster.demo.password (ROSTER_DEMO_PASSWORD) must be set to seed demo accounts");
    }
    Random random = new Random(RANDOM_SEED);

    Map<String, Airport> airportByIata = seedAirports();
    AircraftType a320 = seedAircraftType();
    List<CrewMember> crew = seedCrew(random, airportByIata.get(BASE_IATA));
    seedQualifications(crew, a320);
    seedCredentials(random, crew);
    seedAbsences(random, crew);
    seedUsers(crew, password);
    int pairingCount = seedRoster(random, airportByIata, a320);

    log.info(
        "Demo data seeded: {} airports, {} crew, {} accounts, {} pairings",
        airportByIata.size(),
        crew.size(),
        USERS,
        pairingCount);
  }

  /**
   * Stage 2 (M2): period 2027-01 in DRAFT with its flights and pairings, without assignments.
   * Initial assignments arrive in M3 because PRD 19 creates them through the rule engine.
   */
  private int seedRoster(Random random, Map<String, Airport> airportByIata, AircraftType a320) {
    RosterPeriod period = periods.save(new RosterPeriod(PERIOD_NAME, PERIOD_START, PERIOD_END));
    UUID base = airportByIata.get(BASE_IATA).getId();
    int flightNumber = FIRST_FLIGHT_NUMBER;
    List<DemoRosterPlan.PairingPlan> plans = DemoRosterPlan.build(random);
    for (DemoRosterPlan.PairingPlan plan : plans) {
      RosterPairing pairing = new RosterPairing(period.getId(), plan.code(), base, a320.getId());
      int legNo = 1;
      for (DemoRosterPlan.LegPlan leg : plan.legs()) {
        Flight flight =
            flights.save(
                new Flight(
                    period.getId(),
                    "AD" + flightNumber++,
                    airportByIata.get(leg.origin()).getId(),
                    airportByIata.get(leg.destination()).getId(),
                    leg.departure().atZone(SEED_ZONE).toInstant(),
                    leg.arrival().atZone(SEED_ZONE).toInstant(),
                    a320.getId(),
                    FlightStatus.SCHEDULED));
        pairing.addLeg(flight.getId(), leg.dutyNo(), legNo++);
      }
      pairing.setSpan(
          plan.legs().getFirst().departure().atZone(SEED_ZONE).toInstant(),
          plan.legs().getLast().arrival().atZone(SEED_ZONE).toInstant());
      pairings.save(pairing);
    }
    return plans.size();
  }

  private Map<String, Airport> seedAirports() {
    Map<String, Airport> result = new java.util.LinkedHashMap<>();
    for (AirportSeed seed : AIRPORT_SEEDS) {
      Airport airport =
          airports.save(
              new Airport(seed.iata(), seed.icao(), seed.name(), seed.city(), seed.zone()));
      result.put(seed.iata(), airport);
    }
    return result;
  }

  private AircraftType seedAircraftType() {
    AircraftType a320 = new AircraftType(AIRCRAFT_TYPE_CODE, "Airbus A320 (fiktif)");
    Map<Position, Integer> complement = new EnumMap<>(Position.class);
    complement.put(Position.CAPTAIN, 1);
    complement.put(Position.FIRST_OFFICER, 1);
    complement.put(Position.PURSER, 1);
    complement.put(Position.FLIGHT_ATTENDANT, 3);
    a320.replaceComplements(complement);
    return aircraftTypes.save(a320);
  }

  private List<CrewMember> seedCrew(Random random, Airport base) {
    Set<String> usedNames = new LinkedHashSet<>();
    List<CrewMember> result = new ArrayList<>();
    for (int i = 1; i <= CREW_MEMBERS; i++) {
      String employeeNo = "AD-" + (1000 + i);
      String fullName;
      do {
        fullName =
            FIRST_NAMES.get(random.nextInt(FIRST_NAMES.size()))
                + " "
                + LAST_NAMES.get(random.nextInt(LAST_NAMES.size()));
      } while (!usedNames.add(fullName));
      LocalDate hiredOn = randomDate(random, LocalDate.of(2012, 1, 1), LocalDate.of(2024, 12, 31));
      result.add(
          crewMembers.save(
              new CrewMember(
                  employeeNo, fullName, positionOf(i), base.getId(), CrewStatus.ACTIVE, hiredOn)));
    }
    return result;
  }

  /** AD-1001..1006 captain, 1007..1012 first officer, 1013..1016 purser, the rest cabin crew. */
  private static Position positionOf(int index) {
    if (index <= 6) {
      return Position.CAPTAIN;
    }
    if (index <= 12) {
      return Position.FIRST_OFFICER;
    }
    if (index <= 16) {
      return Position.PURSER;
    }
    return Position.FLIGHT_ATTENDANT;
  }

  private void seedQualifications(List<CrewMember> crew, AircraftType a320) {
    for (CrewMember member : crew) {
      LocalDate from =
          T5_CREW.equals(member.getEmployeeNo())
              ? T5_QUALIFICATION_FROM
              : DEFAULT_QUALIFICATION_FROM;
      qualifications.save(new CrewQualification(member.getId(), a320.getId(), from, null));
    }
  }

  private void seedCredentials(Random random, List<CrewMember> crew) {
    for (CrewMember member : crew) {
      List<CredentialType> types =
          member.getRoleGroup() == RoleGroup.COCKPIT ? COCKPIT_CREDENTIALS : CABIN_CREDENTIALS;
      for (CredentialType type : types) {
        LocalDate validUntil = randomDate(random, CREDENTIAL_EXPIRY_FROM, CREDENTIAL_EXPIRY_TO);
        String referenceNo =
            type == CredentialType.LICENSE
                ? String.format("LIC-%05d", random.nextInt(100_000))
                : null;
        if (T3_CREW.equals(member.getEmployeeNo()) && type == CredentialType.MEDICAL) {
          validUntil = T3_MEDICAL_VALID_UNTIL;
        }
        credentials.save(
            new CrewCredential(
                member.getId(), type, validUntil.minusYears(1), validUntil, referenceNo));
      }
    }
  }

  private void seedAbsences(Random random, List<CrewMember> crew) {
    List<CrewMember> candidates =
        crew.stream().filter(c -> !SCENARIO_CREW.contains(c.getEmployeeNo())).toList();
    Set<CrewMember> chosen = new LinkedHashSet<>();
    while (chosen.size() < RANDOM_ANNUAL_LEAVES) {
      chosen.add(candidates.get(random.nextInt(candidates.size())));
    }
    for (CrewMember member : chosen) {
      int days = 3 + random.nextInt(3);
      LocalDate start = LocalDate.of(2027, 1, 1 + random.nextInt(31 - days + 1));
      absences.save(
          new CrewAbsence(
              member.getId(),
              AbsenceType.ANNUAL_LEAVE,
              start,
              start.plusDays(days - 1L),
              null,
              "Cuti tahunan (data demo)"));
    }
    CrewMember t4 =
        crew.stream().filter(c -> T4_CREW.equals(c.getEmployeeNo())).findFirst().orElseThrow();
    absences.save(
        new CrewAbsence(
            t4.getId(),
            AbsenceType.ANNUAL_LEAVE,
            T4_LEAVE_START,
            T4_LEAVE_END,
            null,
            "Skenario T4: cuti tahunan"));
  }

  private void seedUsers(List<CrewMember> crew, String password) {
    // One hash for every demo account: they share a password and this keeps startup fast.
    String hash = passwordHasher.hash(password);
    users.save(new UserAccount(ADMIN_USERNAME, hash, UserRole.ADMIN, null));
    users.save(new UserAccount(SCHEDULER1_USERNAME, hash, UserRole.SCHEDULER, null));
    users.save(new UserAccount(SCHEDULER2_USERNAME, hash, UserRole.SCHEDULER, null));
    for (CrewMember member : crew) {
      users.save(
          new UserAccount(
              crewUsername(member.getEmployeeNo()), hash, UserRole.CREW, member.getId()));
    }
  }

  private static LocalDate randomDate(Random random, LocalDate from, LocalDate to) {
    long span = ChronoUnit.DAYS.between(from, to);
    return from.plusDays(random.nextInt((int) span + 1));
  }
}
