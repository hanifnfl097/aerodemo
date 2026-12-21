package com.aerodemo.roster.rules;

import java.util.List;

/**
 * One rule of PRD 10. A rule returns its violations with {@code message} left empty; the engine
 * renders the message from the catalog.
 */
public interface Rule {

  /** Rule id, for example R05. */
  String id();

  List<Violation> evaluate(RuleInput input);
}
