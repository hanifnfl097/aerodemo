package com.aerodemo.roster.api.auth.ratelimit;

/**
 * Classic token bucket: holds at most {@code capacity} tokens and refills continuously at {@code
 * capacity} tokens per minute. Time is passed in, so the bucket never reads a clock itself.
 *
 * <p>Counted in exact integer units: one token is 60 000 units and every elapsed millisecond adds
 * {@code capacity} units, so no rounding drift can grant or withhold a request.
 */
final class TokenBucket {

  private static final long UNITS_PER_TOKEN = 60_000L;

  private final long capacity;
  private final long maxUnits;
  private long units;
  private long lastRefillMillis;

  TokenBucket(int capacityPerMinute, long nowMillis) {
    this.capacity = capacityPerMinute;
    this.maxUnits = capacityPerMinute * UNITS_PER_TOKEN;
    this.units = maxUnits;
    this.lastRefillMillis = nowMillis;
  }

  /**
   * Takes one token.
   *
   * @return 0 when the request may pass, otherwise the milliseconds until a token is available
   */
  synchronized long tryConsume(long nowMillis) {
    refill(nowMillis);
    if (units >= UNITS_PER_TOKEN) {
      units -= UNITS_PER_TOKEN;
      return 0L;
    }
    long missing = UNITS_PER_TOKEN - units;
    return (missing + capacity - 1) / capacity;
  }

  /** True when the bucket has been idle long enough to be full again and can be forgotten. */
  synchronized boolean isFull(long nowMillis) {
    refill(nowMillis);
    return units >= maxUnits;
  }

  private void refill(long nowMillis) {
    long elapsed = nowMillis - lastRefillMillis;
    if (elapsed > 0) {
      long added = elapsed >= maxUnits / capacity ? maxUnits : elapsed * capacity;
      units = Math.min(maxUnits, units + added);
      lastRefillMillis = nowMillis;
    }
  }
}
