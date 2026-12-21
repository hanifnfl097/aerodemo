package com.aerodemo.roster.persistence.notification;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The {@code notifications} table (PRD 7.7, 18.2), written in the transaction of the change that
 * triggers it. A filled {@code dedup_key} is inserted at most once, so a retried trigger never
 * duplicates a notification.
 */
@Repository
public class NotificationStore {

  /** A notification to insert; {@code payload} is a JSON document or null. */
  public record NewNotification(
      UUID userId,
      NotificationType type,
      String title,
      String body,
      String payload,
      String dedupKey) {}

  /** A stored notification. */
  public record Row(
      UUID id,
      NotificationType type,
      String title,
      String body,
      String payload,
      Instant readAt,
      Instant createdAt) {}

  private final NamedParameterJdbcTemplate jdbc;

  public NotificationStore(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /** Inserts every notification; one whose dedup key exists already is skipped. */
  @Transactional(propagation = Propagation.MANDATORY)
  public int insertAll(List<NewNotification> notifications) {
    int inserted = 0;
    for (NewNotification n : notifications) {
      inserted +=
          jdbc.update(
              """
              insert into notifications (user_id, type, title, body, payload, dedup_key)
              values (:userId, :type, :title, :body, cast(:payload as jsonb), :dedupKey)
              on conflict (dedup_key) where dedup_key is not null do nothing
              """,
              new MapSqlParameterSource()
                  .addValue("userId", n.userId())
                  .addValue("type", n.type().name())
                  .addValue("title", n.title())
                  .addValue("body", n.body())
                  .addValue("payload", n.payload())
                  .addValue("dedupKey", n.dedupKey()));
    }
    return inserted;
  }

  /** Newest first. */
  public List<Row> page(UUID userId, boolean unreadOnly, int offset, int limit) {
    return jdbc.query(
        "select id, type, title, body, payload::text as payload, read_at, created_at"
            + " from notifications where user_id = :userId"
            + (unreadOnly ? " and read_at is null" : "")
            + " order by created_at desc, id desc offset :offset limit :limit",
        Map.of("userId", userId, "offset", offset, "limit", limit),
        (rs, i) ->
            new Row(
                rs.getObject("id", UUID.class),
                NotificationType.valueOf(rs.getString("type")),
                rs.getString("title"),
                rs.getString("body"),
                rs.getString("payload"),
                instant(rs.getObject("read_at", OffsetDateTime.class)),
                instant(rs.getObject("created_at", OffsetDateTime.class))));
  }

  public long count(UUID userId, boolean unreadOnly) {
    return jdbc.queryForObject(
        "select count(*) from notifications where user_id = :userId"
            + (unreadOnly ? " and read_at is null" : ""),
        Map.of("userId", userId),
        Long.class);
  }

  /** False when the notification does not exist or belongs to someone else. */
  @Transactional
  public boolean markRead(UUID id, UUID userId, Instant at) {
    if (jdbc.queryForObject(
            "select count(*) from notifications where id = :id and user_id = :userId",
            Map.of("id", id, "userId", userId),
            Integer.class)
        == 0) {
      return false;
    }
    jdbc.update(
        "update notifications set read_at = :at where id = :id and read_at is null",
        Map.of("id", id, "at", Timestamp.from(at)));
    return true;
  }

  @Transactional
  public int markAllRead(UUID userId, Instant at) {
    return jdbc.update(
        "update notifications set read_at = :at where user_id = :userId and read_at is null",
        Map.of("userId", userId, "at", Timestamp.from(at)));
  }

  private static Instant instant(OffsetDateTime value) {
    return value == null ? null : value.toInstant();
  }
}
