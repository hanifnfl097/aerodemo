package com.aerodemo.roster.rules.testing;

import java.util.function.Predicate;
import org.jetbrains.jetCheck.Generator;
import org.jetbrains.jetCheck.PropertyChecker;

/**
 * jetCheck with a seed that is always printed (PRD 20: a failing property must be repeatable). Pass
 * {@code -Dproperty.seed=<n>} to rerun with a given seed.
 */
public final class Properties {

  public static final long DEFAULT_SEED = 20270101L;
  public static final int ITERATIONS = 200;

  private Properties() {}

  public static <T> void forAll(String name, Generator<T> generator, Predicate<T> property) {
    long seed = Long.getLong("property.seed", DEFAULT_SEED);
    System.out.println("Property '" + name + "' seed=" + seed);
    PropertyChecker.customized()
        .withSeed(seed)
        .withIterationCount(ITERATIONS)
        .silent()
        .forAll(generator, property);
  }
}
