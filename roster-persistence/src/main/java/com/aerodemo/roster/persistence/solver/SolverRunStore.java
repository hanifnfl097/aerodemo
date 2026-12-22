package com.aerodemo.roster.persistence.solver;

import com.aerodemo.roster.rules.Position;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * The solver queue: tables {@code solver_runs} and {@code solver_suggestions} (PRD 7.7, 17.1).
 *
 * <p>Every status change is one conditional UPDATE that names the statuses it may leave, so the API
 * cancelling a run and the worker finishing it can race without either overwriting the other: the
 * loser updates zero rows. Each change bumps {@code version}. {@code params} and {@code stats} are
 * JSON text.
 */
@Repository
public class SolverRunStore {

  /** One run as stored. */
  public record Run(
      UUID id,
      UUID rosterPeriodId,
      UUID requestedBy,
      SolverRunStatus status,
      String params,
      String workerId,
      Instant startedAt,
      Instant finishedAt,
      Instant heartbeatAt,
      String stats,
      String errorMessage,
      Instant createdAt,
      long version) {}

  /** One stored suggestion. */
  public record Suggestion(
      UUID id,
      UUID solverRunId,
      UUID pairingId,
      String pairingCode,
      UUID crewMemberId,
      Position position,
      int slotNo) {}

  /** A suggestion to store when a run finishes. */
  public record NewSuggestion(UUID pairingId, UUID crewMemberId, Position position, int slotNo) {}

  private static final String RUN_COLUMNS =
      "id, roster_period_id, requested_by, status, params::text as params, worker_id, started_at,"
          + " finished_at, heartbeat_at, stats::text as stats, error_message, created_at, version";

  private final NamedParameterJdbcTemplate jdbc;

  public SolverRunStore(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  // ---- API side ----

  /**
   * Queues a run. A second active run of the same period violates {@code
   * ux_solver_runs_active_period} (V11) and surfaces as a {@code DuplicateKeyException}.
   */
  public UUID insert(UUID rosterPeriodId, UUID requestedBy, String paramsJson) {
    return jdbc.queryForObject(
        """
        insert into solver_runs (roster_period_id, requested_by, status, params)
        values (:period, :user, 'QUEUED', cast(:params as jsonb)) returning id
        """,
        new MapSqlParameterSource()
            .addValue("period", rosterPeriodId)
            .addValue("user", requestedBy)
            .addValue("params", paramsJson),
        UUID.class);
  }

  public Optional<Run> find(UUID id) {
    return jdbc
        .query(
            "select " + RUN_COLUMNS + " from solver_runs where id = :id",
            Map.of("id", id),
            SolverRunStore::run)
        .stream()
        .findFirst();
  }

  /** Runs of a period, newest first. */
  public List<Run> forPeriod(UUID rosterPeriodId) {
    return jdbc.query(
        "select "
            + RUN_COLUMNS
            + " from solver_runs where roster_period_id = :period"
            + " order by created_at desc, id desc",
        Map.of("period", rosterPeriodId),
        SolverRunStore::run);
  }

  public boolean hasActiveRun(UUID rosterPeriodId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "select exists (select 1 from solver_runs where roster_period_id = :period"
                + " and status in ('QUEUED', 'RUNNING'))",
            Map.of("period", rosterPeriodId),
            Boolean.class));
  }

  /** QUEUED or RUNNING to CANCELLED; false when the run had already left those states. */
  public boolean cancel(UUID id, Instant at) {
    return jdbc.update(
            """
            update solver_runs
               set status = 'CANCELLED', finished_at = :at, updated_at = :at,
                   version = version + 1
             where id = :id and status in ('QUEUED', 'RUNNING')
            """,
            new MapSqlParameterSource().addValue("id", id).addValue("at", timestamp(at)))
        == 1;
  }

  /** Suggestions of a run in pairing order (first departure, code), then position and slot. */
  public List<Suggestion> suggestions(UUID solverRunId) {
    return jdbc.query(
        """
        select s.id, s.solver_run_id, s.pairing_id, p.code, s.crew_member_id, s.position, s.slot_no
          from solver_suggestions s
          join pairings p on p.id = s.pairing_id
         where s.solver_run_id = :run
         order by p.span_start, p.code, s.position, s.slot_no
        """,
        Map.of("run", solverRunId),
        SolverRunStore::suggestion);
  }

  /** Number of suggestions per run, for run summaries. */
  public int suggestionCount(UUID solverRunId) {
    Integer count =
        jdbc.queryForObject(
            "select count(*) from solver_suggestions where solver_run_id = :run",
            Map.of("run", solverRunId),
            Integer.class);
    return count == null ? 0 : count;
  }

  /** The given suggestions of a run; ids of another run are ignored. */
  public List<Suggestion> suggestions(UUID solverRunId, Collection<UUID> ids) {
    if (ids.isEmpty()) {
      return List.of();
    }
    return suggestions(solverRunId).stream().filter(s -> ids.contains(s.id())).toList();
  }

  // ---- worker side ----

  /** Active pairings of a period: the ones a run fills (PRD 17.2). */
  public List<UUID> activePairingIds(UUID rosterPeriodId) {
    return jdbc.queryForList(
        "select id from pairings where roster_period_id = :period and status = 'ACTIVE'"
            + " order by span_start, code",
        Map.of("period", rosterPeriodId),
        UUID.class);
  }

  /** SOLVER assignments of a period: released when a run does not lock existing ones. */
  public List<UUID> solverAssignmentIds(UUID rosterPeriodId) {
    return jdbc.queryForList(
        "select a.id from assignments a join pairings p on p.id = a.pairing_id"
            + " where p.roster_period_id = :period and a.source = 'SOLVER' order by a.id",
        Map.of("period", rosterPeriodId),
        UUID.class);
  }

  /**
   * Takes the oldest QUEUED run (PRD 8, 17.1 step 1): {@code FOR UPDATE SKIP LOCKED}, so two
   * workers never take the same run, then marks it RUNNING. Commits before solving starts.
   */
  @Transactional
  public Optional<Run> claimNext(String workerId, Instant at) {
    List<UUID> ids =
        jdbc.queryForList(
            """
            select id from solver_runs
             where status = 'QUEUED'
             order by created_at
             limit 1
             for update skip locked
            """,
            Map.of(),
            UUID.class);
    if (ids.isEmpty()) {
      return Optional.empty();
    }
    UUID id = ids.getFirst();
    jdbc.update(
        """
        update solver_runs
           set status = 'RUNNING', worker_id = :worker, started_at = :at, heartbeat_at = :at,
               updated_at = :at, version = version + 1
         where id = :id
        """,
        new MapSqlParameterSource()
            .addValue("id", id)
            .addValue("worker", workerId)
            .addValue("at", timestamp(at)));
    return find(id);
  }

  /**
   * Refreshes {@code heartbeat_at} of a RUNNING run (PRD 17.1 step 2) and returns the current
   * status, so the worker notices a cancellation.
   */
  public Optional<SolverRunStatus> heartbeat(UUID id, Instant at) {
    jdbc.update(
        "update solver_runs set heartbeat_at = :at where id = :id and status = 'RUNNING'",
        new MapSqlParameterSource().addValue("id", id).addValue("at", timestamp(at)));
    return jdbc
        .queryForList(
            "select status from solver_runs where id = :id", Map.of("id", id), String.class)
        .stream()
        .findFirst()
        .map(SolverRunStatus::valueOf);
  }

  /**
   * Stores the outcome of a RUNNING run with its suggestions in one transaction (PRD 17.1 step 4).
   * Returns false, storing nothing, when the run is no longer RUNNING (cancelled or recovered).
   */
  @Transactional
  public boolean finish(
      UUID id,
      SolverRunStatus status,
      String statsJson,
      String errorMessage,
      Instant at,
      List<NewSuggestion> suggestions) {
    if (status.isActive()) {
      throw new IllegalArgumentException("A run finishes in a final status, not " + status);
    }
    int updated =
        jdbc.update(
            """
            update solver_runs
               set status = :status, stats = cast(:stats as jsonb), error_message = :error,
                   finished_at = :at, updated_at = :at, version = version + 1
             where id = :id and status = 'RUNNING'
            """,
            new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("status", status.name())
                .addValue("stats", statsJson)
                .addValue("error", truncate(errorMessage))
                .addValue("at", timestamp(at)));
    if (updated == 0) {
      return false;
    }
    if (!suggestions.isEmpty()) {
      jdbc.batchUpdate(
          """
          insert into solver_suggestions (solver_run_id, pairing_id, crew_member_id, position,
                                          slot_no)
          values (:run, :pairing, :crew, :position, :slot)
          """,
          suggestions.stream()
              .map(
                  s ->
                      new MapSqlParameterSource()
                          .addValue("run", id)
                          .addValue("pairing", s.pairingId())
                          .addValue("crew", s.crewMemberId())
                          .addValue("position", s.position().name())
                          .addValue("slot", s.slotNo()))
              .toArray(MapSqlParameterSource[]::new));
    }
    return true;
  }

  /**
   * RUNNING runs whose heartbeat is older than {@code staleBefore} become FAILED with {@code
   * WORKER_LOST} (PRD 17.1 step 5). Returns the recovered run ids.
   */
  public List<UUID> recoverStale(Instant staleBefore, Instant at) {
    return jdbc.queryForList(
        """
        update solver_runs
           set status = 'FAILED', error_message = 'WORKER_LOST', finished_at = :at,
               updated_at = :at, version = version + 1
         where status = 'RUNNING' and heartbeat_at < :staleBefore
        returning id
        """,
        new MapSqlParameterSource()
            .addValue("staleBefore", timestamp(staleBefore))
            .addValue("at", timestamp(at)),
        UUID.class);
  }

  private static String truncate(String message) {
    return message == null || message.length() <= 500 ? message : message.substring(0, 500);
  }

  private static Timestamp timestamp(Instant instant) {
    return Timestamp.from(instant);
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
    return value == null ? null : value.toInstant();
  }

  private static Run run(ResultSet rs, int row) throws SQLException {
    return new Run(
        rs.getObject("id", UUID.class),
        rs.getObject("roster_period_id", UUID.class),
        rs.getObject("requested_by", UUID.class),
        SolverRunStatus.valueOf(rs.getString("status")),
        rs.getString("params"),
        rs.getString("worker_id"),
        instant(rs, "started_at"),
        instant(rs, "finished_at"),
        instant(rs, "heartbeat_at"),
        rs.getString("stats"),
        rs.getString("error_message"),
        instant(rs, "created_at"),
        rs.getLong("version"));
  }

  private static Suggestion suggestion(ResultSet rs, int row) throws SQLException {
    return new Suggestion(
        rs.getObject("id", UUID.class),
        rs.getObject("solver_run_id", UUID.class),
        rs.getObject("pairing_id", UUID.class),
        rs.getString("code"),
        rs.getObject("crew_member_id", UUID.class),
        Position.valueOf(rs.getString("position")),
        rs.getInt("slot_no"));
  }
}
