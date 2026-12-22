package com.aerodemo.roster.api.leave;

import com.aerodemo.roster.persistence.roster.PeriodStatus;
import com.aerodemo.roster.persistence.rules.RuleInputLoader;
import com.aerodemo.roster.persistence.rules.RuleSettings;
import com.aerodemo.roster.rules.Absence;
import com.aerodemo.roster.rules.AbsenceType;
import com.aerodemo.roster.rules.Assignment;
import com.aerodemo.roster.rules.Crew;
import com.aerodemo.roster.rules.Pairing;
import com.aerodemo.roster.rules.Position;
import com.aerodemo.roster.rules.RosterSnapshot;
import com.aerodemo.roster.rules.Violation;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Assignments a leave would collide with (PRD 13.8). The rule engine decides, not new logic: the
 * crew member gets the leave as their only absence and R11 ({@code ABSENCE_CONFLICT}) names the
 * assignments it touches, in DRAFT and PUBLISHED periods alike.
 */
@Component
public class LeaveConflicts {

  static final String ABSENCE_CONFLICT = "ABSENCE_CONFLICT";

  /** An assignment inside the leave. */
  public record Conflict(
      UUID assignmentId,
      UUID pairingId,
      String pairingCode,
      Position position,
      Instant spanStart,
      Instant spanEnd) {}

  public record Result(List<Conflict> conflicts, List<Violation> violations) {

    public boolean isEmpty() {
      return conflicts.isEmpty();
    }
  }

  private final RuleInputLoader loader;
  private final RuleSettings settings;

  LeaveConflicts(RuleInputLoader loader, RuleSettings settings) {
    this.loader = loader;
    this.settings = settings;
  }

  @Transactional(readOnly = true)
  public Result check(UUID crewMemberId, AbsenceType type, LocalDate start, LocalDate end) {
    ZoneId zone = settings.zone();
    // One day of margin each side: a duty reports before its pairing starts and releases after it
    // ends, so a pairing just outside the dates can still touch them.
    Instant from = start.minusDays(1).atStartOfDay(zone).toInstant();
    Instant to = end.plusDays(2).atStartOfDay(zone).toInstant();
    RosterSnapshot loaded =
        loader.loadForCrew(
            Set.of(crewMemberId), from, to, EnumSet.of(PeriodStatus.DRAFT, PeriodStatus.PUBLISHED));
    Crew crew = loaded.crew().get(crewMemberId);
    if (crew == null || loaded.assignments().isEmpty()) {
      return new Result(List.of(), List.of());
    }
    Crew onLeave =
        new Crew(
            crew.id(),
            crew.employeeNo(),
            crew.fullName(),
            crew.roleGroup(),
            crew.position(),
            crew.baseAirportId(),
            crew.active(),
            crew.qualifications(),
            crew.credentials(),
            List.of(new Absence(type, start, end)),
            crew.baselineFlightTimeByYear());
    Map<UUID, Crew> crewMap = new HashMap<>(loaded.crew());
    crewMap.put(crewMemberId, onLeave);
    RosterSnapshot snapshot =
        new RosterSnapshot(
            crewMap,
            loaded.pairings(),
            loaded.assignments(),
            loaded.complementByAircraftType(),
            loaded.airportCodes());
    List<Violation> violations =
        settings
            .engine()
            .validate(snapshot, settings.config(), zone, Set.of(crewMemberId))
            .violations()
            .stream()
            .filter(v -> v.code().equals(ABSENCE_CONFLICT))
            .toList();
    Map<UUID, Conflict> conflicts = new LinkedHashMap<>();
    for (Violation violation : violations) {
      for (UUID assignmentId : violation.assignmentIds()) {
        snapshot.assignments().stream()
            .filter(a -> a.id().equals(assignmentId))
            .findFirst()
            .ifPresent(a -> conflicts.putIfAbsent(a.id(), conflict(a, snapshot)));
      }
    }
    return new Result(List.copyOf(conflicts.values()), violations);
  }

  private static Conflict conflict(Assignment assignment, RosterSnapshot snapshot) {
    Pairing pairing = snapshot.pairings().get(assignment.pairingId());
    return new Conflict(
        assignment.id(),
        pairing.id(),
        pairing.code(),
        assignment.position(),
        pairing.spanStart(),
        pairing.spanEnd());
  }
}
