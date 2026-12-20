package com.aerodemo.roster.api.idempotency;

import com.aerodemo.roster.api.common.RosterProperties;
import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.persistence.idempotency.IdempotencyStore;
import com.aerodemo.roster.persistence.idempotency.IdempotencyStore.StoredRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Idempotency-Key handling of PRD 15.3, inside the business transaction. The key row is claimed
 * before the operation runs; a twin request blocks on the unique index until the first commits and
 * then replays its stored response. A failed operation rolls the claim back, so only 2xx responses
 * are ever stored.
 */
@Service
public class IdempotencyService {

  public static final String HEADER = "Idempotency-Key";
  public static final String REPLAYED_HEADER = "Idempotent-Replayed";

  /** {@code idempotency_keys.key} is varchar(80). */
  static final int MAX_KEY_LENGTH = 80;

  private final IdempotencyStore store;
  private final JsonMapper jsonMapper;
  private final RosterProperties properties;
  private final Clock clock;

  public IdempotencyService(
      IdempotencyStore store, JsonMapper jsonMapper, RosterProperties properties, Clock clock) {
    this.store = store;
    this.jsonMapper = jsonMapper;
    this.properties = properties;
    this.clock = clock;
  }

  /** Result of a request; {@code replayed} is true when it came from the stored response. */
  public record Outcome<T>(T body, boolean replayed) {}

  /**
   * Runs {@code operation} once per key. Without a key the operation simply runs.
   *
   * @param request the parsed request body; its JSON form is part of the request hash
   * @param status the success status stored with the response
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public <T> Outcome<T> execute(
      UUID userId,
      String key,
      String method,
      String path,
      Object request,
      int status,
      Class<T> responseType,
      Supplier<T> operation) {
    if (key == null) {
      return new Outcome<>(operation.get(), false);
    }
    if (key.isBlank() || key.length() > MAX_KEY_LENGTH) {
      throw ApiException.invalid(HEADER, "idempotencyKeyTooLong");
    }
    String hash = hash(method, path, request);
    Instant now = clock.instant();
    if (store.tryClaim(userId, key, hash, now, now.plus(properties.idempotency().ttl()))) {
      T body = operation.get();
      store.complete(userId, key, status, jsonMapper.writeValueAsString(body));
      return new Outcome<>(body, false);
    }
    StoredRequest stored = store.find(userId, key).orElseThrow();
    if (!stored.requestHash().equals(hash)) {
      throw ApiException.of(ErrorCode.IDEMPOTENCY_KEY_REUSED);
    }
    return new Outcome<>(jsonMapper.readValue(stored.responseBody(), responseType), true);
  }

  /** SHA-256 of method, path and the parsed body, so spacing and key order do not matter. */
  private String hash(String method, String path, Object request) {
    String canonical = method + " " + path + "\n" + jsonMapper.writeValueAsString(request);
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256")
                  .digest(canonical.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is part of every Java runtime", e);
    }
  }
}
