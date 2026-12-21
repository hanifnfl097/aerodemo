package com.aerodemo.roster.rules;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Validates a roster snapshot against PRD 10 (PRD 9). Pure and deterministic: it reads no clock,
 * changes nothing and is safe to share between threads. Output is ordered by severity (ERROR
 * first), employee number (violations without a crew member last), window start, code, then
 * message, so callers can compare lists as they are.
 */
public final class RuleEngine {

  static final Comparator<Violation> ORDER =
      Comparator.comparing(Violation::severity)
          .thenComparing(Violation::employeeNo, Comparator.nullsLast(Comparator.naturalOrder()))
          .thenComparing(Violation::windowStart, Comparator.nullsLast(Comparator.naturalOrder()))
          .thenComparing(Violation::code)
          .thenComparing(Violation::message);

  private final List<Rule> rules;
  private final MessageCatalog messages;

  public RuleEngine(List<Rule> rules, MessageCatalog messages) {
    this.rules = List.copyOf(rules);
    this.messages = messages;
  }

  /** The engine with all fourteen rules and the shipped message catalog. */
  public static RuleEngine standard() {
    return new RuleEngine(allRules(), MessageCatalog.load());
  }

  public static List<Rule> allRules() {
    return List.of(
        new FlightTime24hRule(),
        new FlightTime7dRule(),
        new FlightTimeMonthRule(),
        new FlightTimeYearRule(),
        new FdpRule(),
        new MinimumRestRule(),
        new ReducedRestRule(),
        new WeeklyRestRule(),
        new QualificationRule(),
        new CredentialRule(),
        new AbsenceRule(),
        new OverlapRule(),
        new EligibilityRule(),
        new ComplementRule());
  }

  public ValidationReport validate(
      RosterSnapshot snapshot, RulesConfig config, ZoneId zone, Set<UUID> crewScope) {
    RuleInput input = new RuleInput(snapshot, config, zone, crewScope);
    List<Violation> violations = new ArrayList<>();
    for (Rule rule : rules) {
      for (Violation violation : rule.evaluate(input)) {
        violations.add(messages.render(violation));
      }
    }
    violations.sort(ORDER);
    return new ValidationReport(violations);
  }
}
