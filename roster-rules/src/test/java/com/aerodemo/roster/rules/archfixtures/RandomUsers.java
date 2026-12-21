package com.aerodemo.roster.rules.archfixtures;

import java.util.Random;

/** Fixtures for the seeded-randomness rule (PRD 20 rule 6). */
public final class RandomUsers {

  private RandomUsers() {}

  /** Allowed: the seed comes from the caller. */
  public static class TakesSeed {
    public int roll(long seed) {
      return new Random(seed).nextInt(6);
    }
  }

  /** Forbidden: an unseeded generator. */
  public static class CreatesUnseededRandom {
    public int roll() {
      return new Random().nextInt(6);
    }
  }

  /** Forbidden: Math.random() uses a hidden unseeded generator. */
  public static class CallsMathRandom {
    public double roll() {
      return Math.random();
    }
  }
}
