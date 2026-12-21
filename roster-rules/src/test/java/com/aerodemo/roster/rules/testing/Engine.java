package com.aerodemo.roster.rules.testing;

import com.aerodemo.roster.rules.Crew;
import com.aerodemo.roster.rules.RosterSnapshot;
import com.aerodemo.roster.rules.RuleEngine;
import com.aerodemo.roster.rules.RulesConfig;
import com.aerodemo.roster.rules.Violation;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Runs the standard engine in WIB for tests. */
public final class Engine {

  public static final RuleEngine STANDARD = RuleEngine.standard();

  private Engine() {}

  public static List<Violation> validate(RosterSnapshot snapshot, Crew... scope) {
    return validate(snapshot, TestRules.defaults(), scope);
  }

  public static List<Violation> validate(
      RosterSnapshot snapshot, RulesConfig config, Crew... scope) {
    Set<UUID> ids = Arrays.stream(scope).map(Crew::id).collect(Collectors.toSet());
    return STANDARD.validate(snapshot, config, Wib.ZONE, ids).violations();
  }

  public static List<String> codes(RosterSnapshot snapshot, Crew... scope) {
    return validate(snapshot, scope).stream().map(Violation::code).toList();
  }

  public static List<String> codes(RosterSnapshot snapshot, RulesConfig config, Crew... scope) {
    return validate(snapshot, config, scope).stream().map(Violation::code).toList();
  }
}
