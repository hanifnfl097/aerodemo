package com.aerodemo.roster.persistence.audit;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Append-only access to {@code audit_events} (PRD 7.7, 15.2). Plain JDBC because {@code before} and
 * {@code after} are jsonb documents passed through as text; there is no update or delete method,
 * and the database trigger rejects both anyway.
 */
@Repository
public class AuditEventStore {

  private static final String COLUMNS =
      "id, occurred_at, actor_user_id, actor_username, actor_role, action, entity_type, entity_id,"
          + " roster_period_id, before::text as before_json, after::text as after_json, request_id";

  private final NamedParameterJdbcTemplate jdbc;

  public AuditEventStore(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /** A row to append; JSON documents are already serialised, null when absent. */
  public record NewAuditEvent(
      Instant occurredAt,
      UUID actorUserId,
      String actorUsername,
      String actorRole,
      String action,
      String entityType,
      UUID entityId,
      UUID rosterPeriodId,
      String beforeJson,
      String afterJson,
      String requestId) {}

  public record AuditEventRow(
      UUID id,
      Instant occurredAt,
      UUID actorUserId,
      String actorUsername,
      String actorRole,
      String action,
      String entityType,
      UUID entityId,
      UUID rosterPeriodId,
      String beforeJson,
      String afterJson,
      String requestId) {}

  /**
   * Search criteria of {@code GET /audit-events}; null means "any". {@code since} is exclusive,
   * {@code [from, to)} follows PRD 12 for instants.
   */
  public record Filter(
      UUID periodId,
      String entityType,
      UUID entityId,
      String actorUsername,
      String actorRole,
      String action,
      Instant since,
      Instant from,
      Instant to) {}

  public UUID insert(NewAuditEvent event) {
    MapSqlParameterSource params =
        new MapSqlParameterSource()
            .addValue("occurredAt", utc(event.occurredAt()))
            .addValue("actorUserId", event.actorUserId())
            .addValue("actorUsername", event.actorUsername())
            .addValue("actorRole", event.actorRole())
            .addValue("action", event.action())
            .addValue("entityType", event.entityType())
            .addValue("entityId", event.entityId())
            .addValue("periodId", event.rosterPeriodId())
            .addValue("before", event.beforeJson())
            .addValue("after", event.afterJson())
            .addValue("requestId", event.requestId());
    return jdbc.queryForObject(
        """
        insert into audit_events (occurred_at, actor_user_id, actor_username, actor_role, action,
                                  entity_type, entity_id, roster_period_id, before, after,
                                  request_id)
        values (:occurredAt, :actorUserId, :actorUsername, :actorRole, :action, :entityType,
                :entityId, :periodId, cast(:before as jsonb), cast(:after as jsonb), :requestId)
        returning id
        """,
        params,
        UUID.class);
  }

  public Optional<AuditEventRow> findById(UUID id) {
    List<AuditEventRow> rows =
        jdbc.query(
            "select " + COLUMNS + " from audit_events where id = :id",
            new MapSqlParameterSource("id", id),
            AuditEventStore::row);
    return rows.stream().findFirst();
  }

  /**
   * Ordered by occurrence in the given direction, ties broken by id in the same direction so pages
   * are stable.
   */
  public Page<AuditEventRow> search(Filter filter, int page, int size, Sort.Direction direction) {
    // Fixed SQL keywords only: the direction never reaches the query as free text.
    String dir = direction == Sort.Direction.ASC ? "asc" : "desc";
    List<String> where = new ArrayList<>();
    MapSqlParameterSource params = new MapSqlParameterSource();
    if (filter.periodId() != null) {
      where.add("roster_period_id = :periodId");
      params.addValue("periodId", filter.periodId());
    }
    if (filter.entityType() != null) {
      where.add("entity_type = :entityType");
      params.addValue("entityType", filter.entityType());
    }
    if (filter.entityId() != null) {
      where.add("entity_id = :entityId");
      params.addValue("entityId", filter.entityId());
    }
    if (filter.actorUsername() != null) {
      where.add("actor_username = :actor");
      params.addValue("actor", filter.actorUsername());
    }
    if (filter.actorRole() != null) {
      where.add("actor_role = :actorRole");
      params.addValue("actorRole", filter.actorRole());
    }
    if (filter.action() != null) {
      where.add("action = :action");
      params.addValue("action", filter.action());
    }
    if (filter.since() != null) {
      where.add("occurred_at > :since");
      params.addValue("since", utc(filter.since()));
    }
    if (filter.from() != null) {
      where.add("occurred_at >= :from");
      params.addValue("from", utc(filter.from()));
    }
    if (filter.to() != null) {
      where.add("occurred_at < :to");
      params.addValue("to", utc(filter.to()));
    }
    String condition = where.isEmpty() ? "" : " where " + String.join(" and ", where);
    Long total =
        jdbc.queryForObject("select count(*) from audit_events" + condition, params, Long.class);
    params.addValue("limit", size).addValue("offset", (long) page * size);
    List<AuditEventRow> rows =
        jdbc.query(
            "select "
                + COLUMNS
                + " from audit_events"
                + condition
                + " order by occurred_at "
                + dir
                + ", id "
                + dir
                + " limit :limit offset :offset",
            params,
            AuditEventStore::row);
    return new PageImpl<>(rows, PageRequest.of(page, size), total == null ? 0 : total);
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
  }

  private static AuditEventRow row(ResultSet rs, int rowNum) throws SQLException {
    return new AuditEventRow(
        rs.getObject("id", UUID.class),
        rs.getObject("occurred_at", OffsetDateTime.class).toInstant(),
        rs.getObject("actor_user_id", UUID.class),
        rs.getString("actor_username"),
        rs.getString("actor_role"),
        rs.getString("action"),
        rs.getString("entity_type"),
        rs.getObject("entity_id", UUID.class),
        rs.getObject("roster_period_id", UUID.class),
        rs.getString("before_json"),
        rs.getString("after_json"),
        rs.getString("request_id"));
  }
}
