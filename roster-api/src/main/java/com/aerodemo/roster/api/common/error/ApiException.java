package com.aerodemo.roster.api.common.error;

import com.aerodemo.roster.rules.Violation;
import java.util.List;

/**
 * Expected failure of a request, translated to {@link ApiError} by the global handler. Carries no
 * user text itself: the message comes from messages_id.properties by error code, field issues by
 * message key, and violations already carry their own explanation.
 */
public class ApiException extends RuntimeException {

  private final ErrorCode code;
  private final transient List<IssueKey> issues;
  private final transient List<Violation> violations;
  private final Long currentVersion;

  /** A field problem whose text is the message key {@code validation.<key>}. */
  public record IssueKey(String field, String key) {}

  protected ApiException(
      ErrorCode code, List<IssueKey> issues, List<Violation> violations, Long currentVersion) {
    super(code.name());
    this.code = code;
    this.issues = List.copyOf(issues);
    this.violations = List.copyOf(violations);
    this.currentVersion = currentVersion;
  }

  public static ApiException of(ErrorCode code) {
    return new ApiException(code, List.of(), List.of(), null);
  }

  public static ApiException notFound() {
    return of(ErrorCode.NOT_FOUND);
  }

  public static ApiException duplicate() {
    return of(ErrorCode.DUPLICATE_RESOURCE);
  }

  public static ApiException periodNotEditable() {
    return of(ErrorCode.PERIOD_NOT_EDITABLE);
  }

  /** A status change that PRD 16 does not allow. */
  public static ApiException stateTransitionInvalid() {
    return of(ErrorCode.STATE_TRANSITION_INVALID);
  }

  public static ApiException versionConflict(long currentVersion) {
    return new ApiException(ErrorCode.VERSION_CONFLICT, List.of(), List.of(), currentVersion);
  }

  /** VALIDATION_FAILED for one field; {@code key} names a message {@code validation.<key>}. */
  public static ApiException invalid(String field, String key) {
    return new ApiException(
        ErrorCode.VALIDATION_FAILED, List.of(new IssueKey(field, key)), List.of(), null);
  }

  /** A code with field issues, e.g. PAIRING_INVALID listing the broken PRD 7.4 rules. */
  public static ApiException withIssues(ErrorCode code, List<IssueKey> issues) {
    return new ApiException(code, issues, List.of(), null);
  }

  /** A code with rule violations, e.g. ASSIGNMENT_REJECTED (PRD 13.5 step 6). */
  public static ApiException withViolations(ErrorCode code, List<Violation> violations) {
    return new ApiException(code, List.of(), violations, null);
  }

  public ErrorCode code() {
    return code;
  }

  public List<IssueKey> issues() {
    return issues;
  }

  public List<Violation> violations() {
    return violations;
  }

  public Long currentVersion() {
    return currentVersion;
  }
}
