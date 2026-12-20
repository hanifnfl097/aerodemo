package com.aerodemo.roster.api.common.error;

import java.util.List;

/**
 * Expected failure of a request, translated to {@link ApiError} by the global handler. Carries no
 * user text itself: the message comes from messages_id.properties by error code.
 */
public class ApiException extends RuntimeException {

  private final ErrorCode code;
  private final transient List<IssueKey> issues;
  private final Long currentVersion;

  /** A field problem whose text is the message key {@code validation.<key>}. */
  public record IssueKey(String field, String key) {}

  protected ApiException(ErrorCode code, List<IssueKey> issues, Long currentVersion) {
    super(code.name());
    this.code = code;
    this.issues = List.copyOf(issues);
    this.currentVersion = currentVersion;
  }

  public static ApiException of(ErrorCode code) {
    return new ApiException(code, List.of(), null);
  }

  public static ApiException notFound() {
    return of(ErrorCode.NOT_FOUND);
  }

  public static ApiException duplicate() {
    return of(ErrorCode.DUPLICATE_RESOURCE);
  }

  public static ApiException versionConflict(long currentVersion) {
    return new ApiException(ErrorCode.VERSION_CONFLICT, List.of(), currentVersion);
  }

  /** VALIDATION_FAILED for one field; {@code key} names a message {@code validation.<key>}. */
  public static ApiException invalid(String field, String key) {
    return new ApiException(ErrorCode.VALIDATION_FAILED, List.of(new IssueKey(field, key)), null);
  }

  public ErrorCode code() {
    return code;
  }

  public List<IssueKey> issues() {
    return issues;
  }

  public Long currentVersion() {
    return currentVersion;
  }
}
