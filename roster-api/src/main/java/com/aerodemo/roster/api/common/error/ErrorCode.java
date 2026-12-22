package com.aerodemo.roster.api.common.error;

import org.springframework.http.HttpStatus;

/**
 * Error codes of PRD 12 that apply so far, plus framework-level codes PRD 12 does not list (405,
 * 406, 413, 415); see ADR 0002.
 */
public enum ErrorCode {
  VALIDATION_FAILED(HttpStatus.BAD_REQUEST),
  MALFORMED_REQUEST(HttpStatus.BAD_REQUEST),
  UNAUTHENTICATED(HttpStatus.UNAUTHORIZED),
  INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED),
  FORBIDDEN(HttpStatus.FORBIDDEN),
  NOT_FOUND(HttpStatus.NOT_FOUND),
  METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED),
  NOT_ACCEPTABLE(HttpStatus.NOT_ACCEPTABLE),
  VERSION_CONFLICT(HttpStatus.CONFLICT),
  DUPLICATE_RESOURCE(HttpStatus.CONFLICT),
  PERIOD_NOT_EDITABLE(HttpStatus.CONFLICT),
  STATE_TRANSITION_INVALID(HttpStatus.CONFLICT),
  SOLVER_RUN_ACTIVE(HttpStatus.CONFLICT),
  PAYLOAD_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE),
  UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE),
  ASSIGNMENT_REJECTED(HttpStatus.UNPROCESSABLE_CONTENT),
  PAIRING_INVALID(HttpStatus.UNPROCESSABLE_CONTENT),
  PERIOD_HAS_ERRORS(HttpStatus.UNPROCESSABLE_CONTENT),
  SWAP_ILLEGAL(HttpStatus.UNPROCESSABLE_CONTENT),
  LEAVE_CONFLICTS_WITH_ASSIGNMENTS(HttpStatus.UNPROCESSABLE_CONTENT),
  IDEMPOTENCY_KEY_REUSED(HttpStatus.UNPROCESSABLE_CONTENT),
  ACCOUNT_LOCKED(HttpStatus.LOCKED),
  PRECONDITION_REQUIRED(HttpStatus.PRECONDITION_REQUIRED),
  RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS),
  INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR);

  private final HttpStatus status;

  ErrorCode(HttpStatus status) {
    this.status = status;
  }

  public HttpStatus status() {
    return status;
  }

  /** Key of the user-facing message in messages_id.properties. */
  public String messageKey() {
    return "error." + name();
  }
}
