package com.aerodemo.roster.rules.testing;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Fixed ids of the reference data tests use. */
public final class Ids {

  public static final UUID CGK = of("airport-CGK");
  public static final UUID SUB = of("airport-SUB");
  public static final UUID A320 = of("type-A320");
  public static final UUID B738 = of("type-B738");

  private Ids() {}

  public static UUID of(String name) {
    return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
  }
}
