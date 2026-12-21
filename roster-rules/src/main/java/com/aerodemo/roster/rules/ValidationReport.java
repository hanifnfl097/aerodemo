package com.aerodemo.roster.rules;

import java.util.List;

/** Engine output (PRD 9): violations in the engine's fixed order. */
public record ValidationReport(List<Violation> violations) {

  public ValidationReport {
    violations = List.copyOf(violations);
  }

  public boolean hasErrors() {
    return errorCount() > 0;
  }

  public long errorCount() {
    return violations.stream().filter(v -> v.severity() == Severity.ERROR).count();
  }

  public long warningCount() {
    return violations.size() - errorCount();
  }
}
