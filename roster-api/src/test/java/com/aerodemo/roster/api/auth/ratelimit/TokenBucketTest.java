package com.aerodemo.roster.api.auth.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TokenBucketTest {

  @Test
  void allowsCapacityRequestsAtOnceThenReportsWait() {
    TokenBucket bucket = new TokenBucket(10, 0);

    for (int i = 0; i < 10; i++) {
      assertThat(bucket.tryConsume(0)).isZero();
    }
    assertThat(bucket.tryConsume(0)).isEqualTo(6_000L);
  }

  @Test
  void refillsContinuously() {
    TokenBucket bucket = new TokenBucket(10, 0);
    for (int i = 0; i < 10; i++) {
      bucket.tryConsume(0);
    }

    assertThat(bucket.tryConsume(3_000)).isEqualTo(3_000L);
    assertThat(bucket.tryConsume(6_000)).isZero();
    assertThat(bucket.tryConsume(6_000)).isPositive();
  }

  @Test
  void neverHoldsMoreThanCapacity() {
    TokenBucket bucket = new TokenBucket(2, 0);

    assertThat(bucket.isFull(3_600_000)).isTrue();
    assertThat(bucket.tryConsume(3_600_000)).isZero();
    assertThat(bucket.tryConsume(3_600_000)).isZero();
    assertThat(bucket.tryConsume(3_600_000)).isPositive();
    assertThat(bucket.isFull(3_600_000)).isFalse();
  }

  @Test
  void clockGoingBackwardsDoesNotAddTokens() {
    TokenBucket bucket = new TokenBucket(1, 10_000);
    bucket.tryConsume(10_000);

    assertThat(bucket.tryConsume(5_000)).isPositive();
  }
}
