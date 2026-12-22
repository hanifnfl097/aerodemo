package com.aerodemo.roster.solver.testsupport;

import com.aerodemo.roster.solver.worker.OrToolsNative;
import java.util.Optional;
import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Skips a test class when OR-Tools cannot run in this JVM: a Windows JDK whose bundled C++ runtime
 * is too old (ADR 0002). CI runs on Linux, where every solver test executes.
 */
public class OrToolsAvailable implements ExecutionCondition {

  @Override
  public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context) {
    Optional<String> problem = OrToolsNative.incompatibility();
    return problem
        .map(ConditionEvaluationResult::disabled)
        .orElseGet(() -> ConditionEvaluationResult.enabled("OR-Tools can load"));
  }
}
