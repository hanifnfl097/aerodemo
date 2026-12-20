package com.aerodemo.roster.persistence.idempotency;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * {@code idempotency_keys} (PRD 7.7, 15.3). Every method runs inside the caller's business
 * transaction: the key row and the stored response commit or roll back together with the change.
 */
@Repository
public class IdempotencyStore {

  private final NamedParameterJdbcTemplate jdbc;

  public IdempotencyStore(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /** A key seen before: its request hash and, once completed, the first response. */
  public record StoredRequest(String requestHash, Integer responseStatus, String responseBody) {}

  /**
   * Claims the key for this request. A twin request in another open transaction makes this call
   * wait on the unique index until that transaction ends (PRD 15.3 item 4). An expired row is
   * dropped first so the key can be used again.
   *
   * @return true when this request owns the key, false when a committed row already exists
   */
  public boolean tryClaim(
      UUID userId, String key, String requestHash, Instant now, Instant expires) {
    MapSqlParameterSource params =
        new MapSqlParameterSource()
            .addValue("userId", userId)
            .addValue("key", key)
            .addValue("hash", requestHash)
            .addValue("now", utc(now))
            .addValue("expires", utc(expires));
    jdbc.update(
        "delete from idempotency_keys where user_id = :userId and key = :key and expires_at <= :now",
        params);
    int inserted =
        jdbc.update(
            """
            insert into idempotency_keys (key, user_id, request_hash, expires_at)
            values (:key, :userId, :hash, :expires)
            on conflict (user_id, key) do nothing
            """,
            params);
    return inserted == 1;
  }

  public Optional<StoredRequest> find(UUID userId, String key) {
    List<StoredRequest> rows =
        jdbc.query(
            """
            select request_hash, response_status, response_body::text as body
            from idempotency_keys where user_id = :userId and key = :key
            """,
            new MapSqlParameterSource().addValue("userId", userId).addValue("key", key),
            (rs, n) ->
                new StoredRequest(
                    rs.getString("request_hash"),
                    rs.getObject("response_status", Integer.class),
                    rs.getString("body")));
    return rows.stream().findFirst();
  }

  /** Stores the 2xx response of the request that claimed the key. */
  public void complete(UUID userId, String key, int status, String bodyJson) {
    jdbc.update(
        """
        update idempotency_keys set response_status = :status, response_body = cast(:body as jsonb)
        where user_id = :userId and key = :key
        """,
        new MapSqlParameterSource()
            .addValue("userId", userId)
            .addValue("key", key)
            .addValue("status", status)
            .addValue("body", bodyJson));
  }

  /** Daily clean-up (PRD 15.3 item 6); the scheduled job arrives with the other jobs. */
  public int deleteExpired(Instant now) {
    return jdbc.update(
        "delete from idempotency_keys where expires_at <= :now",
        new MapSqlParameterSource("now", utc(now)));
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
