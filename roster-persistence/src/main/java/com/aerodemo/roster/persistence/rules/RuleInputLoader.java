package com.aerodemo.roster.persistence.rules;

import com.aerodemo.roster.persistence.roster.PeriodStatus;
import com.aerodemo.roster.rules.Absence;
import com.aerodemo.roster.rules.AbsenceType;
import com.aerodemo.roster.rules.Assignment;
import com.aerodemo.roster.rules.Credential;
import com.aerodemo.roster.rules.CredentialType;
import com.aerodemo.roster.rules.Crew;
import com.aerodemo.roster.rules.Leg;
import com.aerodemo.roster.rules.Pairing;
import com.aerodemo.roster.rules.Position;
import com.aerodemo.roster.rules.Qualification;
import com.aerodemo.roster.rules.RoleGroup;
import com.aerodemo.roster.rules.RosterSnapshot;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Builds the {@link RosterSnapshot} the rules need from the database (PRD 9 "Pemuat input").
 *
 * <p>The window runs from 1 January of the period's year (calendar zone) minus 7 days to the end of
 * the period: enough for the 7-day, month and year limits. It holds:
 *
 * <ul>
 *   <li>crew: the given scope, inactive members included so R13 can report them; for an empty
 *       scope, every active crew member plus anyone assigned within the window;
 *   <li>their assignments within the window, with those assignments' pairings;
 *   <li>for an empty scope, every active pairing of the period (R14 needs the empty ones too);
 *   <li>the extra pairings a caller is about to assign;
 *   <li>qualifications, credentials, absences and hour baselines of the loaded crew; the complement
 *       of every aircraft type; airport codes.
 * </ul>
 *
 * Reads run in a fixed number of queries whatever the roster size. Cancelled pairings are left out.
 */
@Repository
public class RuleInputLoader {

  private final NamedParameterJdbcTemplate jdbc;

  public RuleInputLoader(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /** Start and end of the load window for a period. */
  public record Window(Instant from, Instant to) {}

  @Transactional(readOnly = true)
  public RosterSnapshot load(
      UUID periodId, Collection<UUID> crewScope, Collection<UUID> extraPairingIds, ZoneId zone) {
    Window window = window(periodId, zone);
    MapSqlParameterSource params =
        new MapSqlParameterSource()
            .addValue("period", periodId)
            .addValue("from", Timestamp.from(window.from()))
            .addValue("to", Timestamp.from(window.to()));

    Set<UUID> crewIds = new LinkedHashSet<>(crewScope);
    if (crewIds.isEmpty()) {
      crewIds.addAll(
          jdbc.queryForList(
              "select id from crew_members where status = 'ACTIVE'"
                  + " union select a.crew_member_id from assignments a"
                  + " join pairings p on p.id = a.pairing_id and p.status = 'ACTIVE'"
                  + " where a.span_end > :from and a.span_start < :to",
              params,
              UUID.class));
    }
    params.addValue("crew", crewIds.isEmpty() ? List.of(new UUID(0, 0)) : crewIds);

    List<Assignment> assignments =
        jdbc.query(
            "select a.id, a.pairing_id, a.crew_member_id, a.position, a.slot_no from assignments a"
                + " join pairings p on p.id = a.pairing_id and p.status = 'ACTIVE'"
                + " where a.crew_member_id in (:crew) and a.span_end > :from and a.span_start < :to"
                + " order by a.span_start, a.id",
            params,
            (rs, i) ->
                new Assignment(
                    rs.getObject("id", UUID.class),
                    rs.getObject("pairing_id", UUID.class),
                    rs.getObject("crew_member_id", UUID.class),
                    Position.valueOf(rs.getString("position")),
                    rs.getInt("slot_no")));

    Set<UUID> pairingIds = new LinkedHashSet<>();
    assignments.forEach(a -> pairingIds.add(a.pairingId()));
    pairingIds.addAll(extraPairingIds);
    if (crewScope.isEmpty()) {
      pairingIds.addAll(
          jdbc.queryForList(
              "select id from pairings where roster_period_id = :period and status = 'ACTIVE'",
              params,
              UUID.class));
    }

    return snapshot(crewIds, pairingIds, assignments);
  }

  /**
   * Snapshot of some crew members over any window (PRD 13.6 schedule and limits): their assignments
   * whose span overlaps {@code [from, to)} in active pairings of periods with one of the given
   * statuses, with those pairings. Same fixed number of queries as {@link #load}.
   */
  @Transactional(readOnly = true)
  public RosterSnapshot loadForCrew(
      Collection<UUID> crewIds, Instant from, Instant to, Collection<PeriodStatus> statuses) {
    if (crewIds.isEmpty() || statuses.isEmpty()) {
      return snapshot(Set.of(), Set.of(), List.of());
    }
    MapSqlParameterSource params =
        new MapSqlParameterSource()
            .addValue("crew", crewIds)
            .addValue("from", Timestamp.from(from))
            .addValue("to", Timestamp.from(to))
            .addValue("statuses", statuses.stream().map(Enum::name).toList());
    List<Assignment> assignments =
        jdbc.query(
            "select a.id, a.pairing_id, a.crew_member_id, a.position, a.slot_no from assignments a"
                + " join pairings p on p.id = a.pairing_id and p.status = 'ACTIVE'"
                + " join roster_periods r on r.id = p.roster_period_id and r.status in (:statuses)"
                + " where a.crew_member_id in (:crew) and a.span_end > :from and a.span_start < :to"
                + " order by a.span_start, a.id",
            params,
            (rs, i) ->
                new Assignment(
                    rs.getObject("id", UUID.class),
                    rs.getObject("pairing_id", UUID.class),
                    rs.getObject("crew_member_id", UUID.class),
                    Position.valueOf(rs.getString("position")),
                    rs.getInt("slot_no")));
    Set<UUID> pairingIds = new LinkedHashSet<>();
    assignments.forEach(a -> pairingIds.add(a.pairingId()));
    return snapshot(new LinkedHashSet<>(crewIds), pairingIds, assignments);
  }

  private RosterSnapshot snapshot(
      Set<UUID> crewIds, Set<UUID> pairingIds, List<Assignment> assignments) {
    return new RosterSnapshot(
        loadCrew(crewIds),
        loadPairings(pairingIds),
        assignments,
        loadComplements(),
        jdbc
            .query(
                "select id, iata_code from airports",
                Map.of(),
                (rs, i) ->
                    Map.entry(rs.getObject("id", UUID.class), rs.getString("iata_code").trim()))
            .stream()
            .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue)));
  }

  /** The load window of a period: 1 January of its year minus 7 days, to the day after its end. */
  public Window window(UUID periodId, ZoneId zone) {
    Map<String, Object> period =
        jdbc.queryForMap(
            "select start_date, end_date from roster_periods where id = :id",
            Map.of("id", periodId));
    LocalDate start = ((Date) period.get("start_date")).toLocalDate();
    LocalDate end = ((Date) period.get("end_date")).toLocalDate();
    return new Window(
        LocalDate.of(start.getYear(), 1, 1).minusDays(7).atStartOfDay(zone).toInstant(),
        end.plusDays(1).atStartOfDay(zone).toInstant());
  }

  private Map<UUID, Crew> loadCrew(Set<UUID> crewIds) {
    if (crewIds.isEmpty()) {
      return Map.of();
    }
    Map<String, Object> ids = Map.of("crew", crewIds);
    Map<UUID, List<Qualification>> qualifications = new HashMap<>();
    jdbc.query(
        "select crew_member_id, aircraft_type_id, valid_from, valid_until from crew_qualifications"
            + " where crew_member_id in (:crew) order by valid_from, id",
        ids,
        rs -> {
          qualifications
              .computeIfAbsent(rs.getObject("crew_member_id", UUID.class), k -> new ArrayList<>())
              .add(
                  new Qualification(
                      rs.getObject("aircraft_type_id", UUID.class),
                      date(rs, "valid_from"),
                      date(rs, "valid_until")));
        });
    Map<UUID, List<Credential>> credentials = new HashMap<>();
    jdbc.query(
        "select crew_member_id, type, valid_from, valid_until from crew_credentials"
            + " where crew_member_id in (:crew) order by valid_from, id",
        ids,
        rs -> {
          credentials
              .computeIfAbsent(rs.getObject("crew_member_id", UUID.class), k -> new ArrayList<>())
              .add(
                  new Credential(
                      CredentialType.valueOf(rs.getString("type")),
                      date(rs, "valid_from"),
                      date(rs, "valid_until")));
        });
    Map<UUID, List<Absence>> absences = new HashMap<>();
    jdbc.query(
        "select crew_member_id, type, start_date, end_date from crew_absences"
            + " where crew_member_id in (:crew) order by start_date, id",
        ids,
        rs -> {
          absences
              .computeIfAbsent(rs.getObject("crew_member_id", UUID.class), k -> new ArrayList<>())
              .add(
                  new Absence(
                      AbsenceType.valueOf(rs.getString("type")),
                      date(rs, "start_date"),
                      date(rs, "end_date")));
        });
    Map<UUID, Map<Integer, Duration>> baselines = new HashMap<>();
    jdbc.query(
        "select crew_member_id, calendar_year, flight_minutes from crew_hour_baselines"
            + " where crew_member_id in (:crew)",
        ids,
        rs -> {
          baselines
              .computeIfAbsent(rs.getObject("crew_member_id", UUID.class), k -> new HashMap<>())
              .put(rs.getInt("calendar_year"), Duration.ofMinutes(rs.getInt("flight_minutes")));
        });
    Map<UUID, Crew> crew = new LinkedHashMap<>();
    jdbc.query(
        "select id, employee_no, full_name, role_group, position, base_airport_id, status"
            + " from crew_members where id in (:crew) order by employee_no",
        ids,
        rs -> {
          UUID id = rs.getObject("id", UUID.class);
          crew.put(
              id,
              new Crew(
                  id,
                  rs.getString("employee_no"),
                  rs.getString("full_name"),
                  RoleGroup.valueOf(rs.getString("role_group")),
                  Position.valueOf(rs.getString("position")),
                  rs.getObject("base_airport_id", UUID.class),
                  "ACTIVE".equals(rs.getString("status")),
                  qualifications.getOrDefault(id, List.of()),
                  credentials.getOrDefault(id, List.of()),
                  absences.getOrDefault(id, List.of()),
                  baselines.getOrDefault(id, Map.of())));
        });
    return crew;
  }

  private Map<UUID, Pairing> loadPairings(Set<UUID> pairingIds) {
    if (pairingIds.isEmpty()) {
      return Map.of();
    }
    record Head(String code, UUID type, String typeCode, UUID base) {}
    Map<UUID, Head> heads = new LinkedHashMap<>();
    Map<String, Object> ids = Map.of("pairings", pairingIds);
    jdbc.query(
        "select p.id, p.code, p.aircraft_type_id, t.code as type_code, p.base_airport_id"
            + " from pairings p join aircraft_types t on t.id = p.aircraft_type_id"
            + " where p.id in (:pairings) and p.status = 'ACTIVE'",
        ids,
        rs -> {
          heads.put(
              rs.getObject("id", UUID.class),
              new Head(
                  rs.getString("code"),
                  rs.getObject("aircraft_type_id", UUID.class),
                  rs.getString("type_code"),
                  rs.getObject("base_airport_id", UUID.class)));
        });
    Map<UUID, List<Leg>> legs = new HashMap<>();
    jdbc.query(
        "select l.pairing_id, l.flight_id, f.flight_no, o.iata_code as origin,"
            + " d.iata_code as destination, l.duty_no, l.leg_no, f.sched_departure, f.sched_arrival"
            + " from pairing_legs l join flights f on f.id = l.flight_id"
            + " join airports o on o.id = f.origin_id join airports d on d.id = f.destination_id"
            + " where l.pairing_id in (:pairings) order by l.pairing_id, l.leg_no",
        ids,
        rs -> {
          legs.computeIfAbsent(rs.getObject("pairing_id", UUID.class), k -> new ArrayList<>())
              .add(
                  new Leg(
                      rs.getObject("flight_id", UUID.class),
                      rs.getString("flight_no"),
                      rs.getString("origin").trim(),
                      rs.getString("destination").trim(),
                      rs.getInt("duty_no"),
                      rs.getInt("leg_no"),
                      instant(rs, "sched_departure"),
                      instant(rs, "sched_arrival")));
        });
    Map<UUID, Pairing> pairings = new LinkedHashMap<>();
    heads.forEach(
        (id, head) -> {
          List<Leg> ofPairing = legs.get(id);
          if (ofPairing != null) {
            pairings.put(
                id,
                new Pairing(id, head.code(), head.type(), head.typeCode(), head.base(), ofPairing));
          }
        });
    return pairings;
  }

  private Map<UUID, Map<Position, Integer>> loadComplements() {
    Map<UUID, Map<Position, Integer>> complements = new HashMap<>();
    jdbc.query(
        "select aircraft_type_id, position, required_count from aircraft_type_complements",
        Map.of(),
        rs -> {
          complements
              .computeIfAbsent(
                  rs.getObject("aircraft_type_id", UUID.class), k -> new EnumMap<>(Position.class))
              .put(Position.valueOf(rs.getString("position")), rs.getInt("required_count"));
        });
    return complements;
  }

  private static LocalDate date(ResultSet rs, String column) throws SQLException {
    Date value = rs.getDate(column);
    return value == null ? null : value.toLocalDate();
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    return rs.getObject(column, java.time.OffsetDateTime.class).toInstant();
  }
}
