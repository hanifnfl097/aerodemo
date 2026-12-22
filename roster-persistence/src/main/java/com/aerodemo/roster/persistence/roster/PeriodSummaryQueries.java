package com.aerodemo.roster.persistence.roster;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Aggregates of one roster period (PRD 13.4 summary, 18.2 recipients), computed in SQL over the
 * active pairings of the period. Cancelled pairings are left out, as in the rule input.
 */
@Repository
public class PeriodSummaryQueries {

  /** Active pairings, the seats their complement requires and the seats filled. */
  public record Slots(int pairings, int required, int filled) {}

  /**
   * One assigned crew member: assignments in the period and the block time of the legs that depart
   * inside {@code [from, to)}.
   */
  public record CrewTotal(
      UUID crewMemberId, String employeeNo, String fullName, int assignments, long flightMinutes) {}

  private final NamedParameterJdbcTemplate jdbc;

  public PeriodSummaryQueries(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Transactional(readOnly = true)
  public Slots slots(UUID periodId) {
    Map<String, Object> params = Map.of("period", periodId);
    return jdbc.queryForObject(
        """
        select count(*) as pairings,
               coalesce(sum(c.required), 0) as required,
               coalesce(sum(f.filled), 0) as filled
        from pairings p
        left join (select aircraft_type_id, sum(required_count) as required
                   from aircraft_type_complements group by aircraft_type_id) c
          on c.aircraft_type_id = p.aircraft_type_id
        left join (select pairing_id, count(*) as filled from assignments group by pairing_id) f
          on f.pairing_id = p.id
        where p.roster_period_id = :period and p.status = 'ACTIVE'
        """,
        params,
        (rs, i) -> new Slots(rs.getInt("pairings"), rs.getInt("required"), rs.getInt("filled")));
  }

  /** Ordered by employee number. */
  @Transactional(readOnly = true)
  public List<CrewTotal> crewTotals(UUID periodId, Instant from, Instant to) {
    return jdbc.query(
        """
        select cm.id, cm.employee_no, cm.full_name,
               count(distinct a.id) as assignments,
               coalesce(sum(extract(epoch from f.sched_arrival - f.sched_departure) / 60)
                 filter (where f.sched_departure >= :from and f.sched_departure < :to), 0)
                 as minutes
        from assignments a
        join pairings p on p.id = a.pairing_id
          and p.status = 'ACTIVE' and p.roster_period_id = :period
        join crew_members cm on cm.id = a.crew_member_id
        join pairing_legs pl on pl.pairing_id = p.id
        join flights f on f.id = pl.flight_id
        group by cm.id, cm.employee_no, cm.full_name
        order by cm.employee_no
        """,
        Map.of("period", periodId, "from", Timestamp.from(from), "to", Timestamp.from(to)),
        (rs, i) ->
            new CrewTotal(
                rs.getObject("id", UUID.class),
                rs.getString("employee_no"),
                rs.getString("full_name"),
                rs.getInt("assignments"),
                Math.round(rs.getDouble("minutes"))));
  }

  /** Crew members holding at least one assignment on an active pairing of the period. */
  @Transactional(readOnly = true)
  public List<UUID> assignedCrew(UUID periodId) {
    return jdbc.queryForList(
        """
        select distinct a.crew_member_id from assignments a
        join pairings p on p.id = a.pairing_id
        where p.roster_period_id = :period and p.status = 'ACTIVE'
        """,
        Map.of("period", periodId),
        UUID.class);
  }

  /** Period of each pairing id given. */
  @Transactional(readOnly = true)
  public Map<UUID, UUID> periodOfPairings(java.util.Collection<UUID> pairingIds) {
    if (pairingIds.isEmpty()) {
      return Map.of();
    }
    Map<UUID, UUID> result = new java.util.HashMap<>();
    jdbc.query(
        "select id, roster_period_id from pairings where id in (:ids)",
        Map.of("ids", pairingIds),
        rs -> {
          result.put(rs.getObject("id", UUID.class), rs.getObject("roster_period_id", UUID.class));
        });
    return result;
  }
}
