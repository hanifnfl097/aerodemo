package com.aerodemo.roster.api.common.error;

import com.aerodemo.roster.api.common.metrics.RosterMetrics;
import com.aerodemo.roster.api.common.metrics.RosterMetrics.ConflictType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.metadata.ConstraintDescriptor;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.hibernate.StaleStateException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.orm.jpa.JpaSystemException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestValueException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Translates every exception into the error format of PRD 12. Stack traces never reach the client;
 * unexpected errors are logged with the request id and answered with INTERNAL_ERROR only.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  /** PostgreSQL unique_violation and exclusion_violation (overlapping absences). */
  private static final Set<String> DUPLICATE_SQL_STATES = Set.of("23505", "23P01");

  /** Hibernate's text when a versioned UPDATE ... RETURNING found no row. */
  private static final String LOST_UPDATE_MESSAGE = "returned no natively generated values";

  /** Constraint attributes that may appear in messages, e.g. "{max}". */
  private static final Set<String> MESSAGE_ATTRIBUTES = Set.of("min", "max", "value", "regexp");

  /** PostgreSQL exclusion_violation: overlapping assignment or absence spans. */
  private static final String EXCLUSION_VIOLATION = "23P01";

  private final ApiErrors errors;
  private final ApiMessages messages;
  private final ViolationViews violations;
  private final RosterMetrics metrics;

  public GlobalExceptionHandler(
      ApiErrors errors, ApiMessages messages, ViolationViews violations, RosterMetrics metrics) {
    this.errors = errors;
    this.messages = messages;
    this.violations = violations;
    this.metrics = metrics;
  }

  @ExceptionHandler(ApiException.class)
  ResponseEntity<ApiError> handleApi(ApiException e, HttpServletRequest request) {
    List<ApiError.FieldIssue> details =
        e.issues().stream()
            .map(i -> new ApiError.FieldIssue(i.field(), messages.issue(i.key())))
            .toList();
    return respond(
        errors.build(
            e.code(), request, details, violations.of(e.violations()), e.currentVersion()));
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<ApiError> handleInvalidBody(
      MethodArgumentNotValidException e, HttpServletRequest request) {
    List<ApiError.FieldIssue> details = new ArrayList<>();
    for (FieldError error : e.getBindingResult().getFieldErrors()) {
      details.add(new ApiError.FieldIssue(error.getField(), issueText(error)));
    }
    for (ObjectError error : e.getBindingResult().getGlobalErrors()) {
      details.add(new ApiError.FieldIssue(error.getObjectName(), issueText(error)));
    }
    return validationFailed(details, request);
  }

  @ExceptionHandler(HandlerMethodValidationException.class)
  ResponseEntity<ApiError> handleInvalidParameters(
      HandlerMethodValidationException e, HttpServletRequest request) {
    List<ApiError.FieldIssue> details = new ArrayList<>();
    e.getParameterValidationResults()
        .forEach(
            result -> {
              String name = result.getMethodParameter().getParameterName();
              if (result.getContainerIndex() != null) {
                name = name + "[" + result.getContainerIndex() + "]";
              }
              if (result instanceof ParameterErrors errorsOfBean) {
                for (FieldError error : errorsOfBean.getFieldErrors()) {
                  details.add(
                      new ApiError.FieldIssue(name + "." + error.getField(), issueText(error)));
                }
                for (ObjectError error : errorsOfBean.getGlobalErrors()) {
                  details.add(new ApiError.FieldIssue(name, issueText(error)));
                }
              } else {
                String field = name;
                result
                    .getResolvableErrors()
                    .forEach(
                        error -> details.add(new ApiError.FieldIssue(field, issueText(error))));
              }
            });
    return validationFailed(details, request);
  }

  @ExceptionHandler(ConstraintViolationException.class)
  ResponseEntity<ApiError> handleConstraintViolations(
      ConstraintViolationException e, HttpServletRequest request) {
    List<ApiError.FieldIssue> details =
        e.getConstraintViolations().stream()
            .map(v -> new ApiError.FieldIssue(lastNode(v), issueText(v.getConstraintDescriptor())))
            .toList();
    return validationFailed(details, request);
  }

  @ExceptionHandler(MissingRequestValueException.class)
  ResponseEntity<ApiError> handleMissingValue(
      MissingRequestValueException e, HttpServletRequest request) {
    String name =
        e instanceof MissingServletRequestParameterException missing
            ? missing.getParameterName()
            : "request";
    return validationFailed(
        List.of(new ApiError.FieldIssue(name, messages.issue("NotNull"))), request);
  }

  @ExceptionHandler({
    HttpMessageNotReadableException.class,
    MethodArgumentTypeMismatchException.class
  })
  ResponseEntity<ApiError> handleMalformed(Exception e, HttpServletRequest request) {
    for (Throwable cause = e; cause != null; cause = cause.getCause()) {
      if (cause instanceof PayloadTooLargeException) {
        return respond(errors.build(ErrorCode.PAYLOAD_TOO_LARGE, request));
      }
    }
    log.debug("Malformed request: {}", e.getMessage());
    return respond(errors.build(ErrorCode.MALFORMED_REQUEST, request));
  }

  @ExceptionHandler(NoResourceFoundException.class)
  ResponseEntity<ApiError> handleNoResource(HttpServletRequest request) {
    return respond(errors.build(ErrorCode.NOT_FOUND, request));
  }

  @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
  ResponseEntity<ApiError> handleMethod(HttpServletRequest request) {
    return respond(errors.build(ErrorCode.METHOD_NOT_ALLOWED, request));
  }

  @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
  ResponseEntity<ApiError> handleMediaType(HttpServletRequest request) {
    return respond(errors.build(ErrorCode.UNSUPPORTED_MEDIA_TYPE, request));
  }

  @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
  ResponseEntity<ApiError> handleNotAcceptable(HttpServletRequest request) {
    return respond(errors.build(ErrorCode.NOT_ACCEPTABLE, request));
  }

  /** Method security (@PreAuthorize) denies after authentication: the role is not allowed. */
  @ExceptionHandler({AccessDeniedException.class, AuthorizationDeniedException.class})
  ResponseEntity<ApiError> handleAccessDenied(HttpServletRequest request) {
    return respond(errors.build(ErrorCode.FORBIDDEN, request));
  }

  @ExceptionHandler(AuthenticationException.class)
  ResponseEntity<ApiError> handleAuthentication(HttpServletRequest request) {
    return respond(errors.build(ErrorCode.UNAUTHENTICATED, request));
  }

  /** A concurrent writer won the race after the If-Match check passed. */
  @ExceptionHandler({ObjectOptimisticLockingFailureException.class, StaleStateException.class})
  ResponseEntity<ApiError> handleOptimisticLock(HttpServletRequest request) {
    return respond(errors.build(ErrorCode.VERSION_CONFLICT, request));
  }

  /**
   * A versioned UPDATE that lost a race touches no row. Because {@code updated_at} is generated by
   * the database and read back with RETURNING, Hibernate reports the empty result as "no natively
   * generated values" instead of a stale-state error; it is the same version conflict.
   */
  @ExceptionHandler(JpaSystemException.class)
  ResponseEntity<ApiError> handleJpaSystem(JpaSystemException e, HttpServletRequest request) {
    if (Constraints.violated(e, LOST_UPDATE_MESSAGE)) {
      return respond(errors.build(ErrorCode.VERSION_CONFLICT, request));
    }
    return unexpected(e, request);
  }

  @ExceptionHandler(DataIntegrityViolationException.class)
  ResponseEntity<ApiError> handleIntegrity(
      DataIntegrityViolationException e, HttpServletRequest request) {
    String state = sqlState(e);
    if (state != null && DUPLICATE_SQL_STATES.contains(state)) {
      ApiError body = errors.build(ErrorCode.DUPLICATE_RESOURCE, request);
      metrics.conflict(
          EXCLUSION_VIOLATION.equals(state) ? ConflictType.OVERLAP : ConflictType.DUPLICATE);
      return ResponseEntity.status(body.status()).body(body);
    }
    return unexpected(e, request);
  }

  /**
   * Last resort. Remaining Spring MVC exceptions carry their own 4xx status and map to the first
   * code with that status; everything else is INTERNAL_ERROR.
   */
  @ExceptionHandler(Exception.class)
  ResponseEntity<ApiError> unexpected(Exception e, HttpServletRequest request) {
    if (e instanceof ErrorResponse withStatus && withStatus.getStatusCode().is4xxClientError()) {
      int status = withStatus.getStatusCode().value();
      for (ErrorCode code : ErrorCode.values()) {
        if (code.status().value() == status) {
          return respond(errors.build(code, request));
        }
      }
    }
    log.error("Unexpected error on {} {}", request.getMethod(), request.getRequestURI(), e);
    return respond(errors.build(ErrorCode.INTERNAL_ERROR, request));
  }

  private ResponseEntity<ApiError> validationFailed(
      List<ApiError.FieldIssue> details, HttpServletRequest request) {
    List<ApiError.FieldIssue> sorted =
        details.stream()
            .sorted(
                Comparator.comparing(ApiError.FieldIssue::field)
                    .thenComparing(ApiError.FieldIssue::issue))
            .toList();
    return respond(errors.build(ErrorCode.VALIDATION_FAILED, request, sorted, null));
  }

  /** The response, counting version conflicts and duplicates in {@code roster.api.conflicts}. */
  private ResponseEntity<ApiError> respond(ApiError body) {
    if (ErrorCode.VERSION_CONFLICT.name().equals(body.code())) {
      metrics.conflict(ConflictType.VERSION);
    } else if (ErrorCode.DUPLICATE_RESOURCE.name().equals(body.code())) {
      metrics.conflict(ConflictType.DUPLICATE);
    }
    return ResponseEntity.status(body.status()).body(body);
  }

  private String issueText(MessageSourceResolvable error) {
    if (error instanceof org.springframework.validation.ObjectError objectError) {
      try {
        ConstraintViolation<?> violation = objectError.unwrap(ConstraintViolation.class);
        return issueText(violation.getConstraintDescriptor());
      } catch (IllegalArgumentException notAViolation) {
        // A binding error such as a type mismatch on one field.
      }
    }
    String[] codes = error.getCodes();
    String key = codes == null || codes.length == 0 ? "invalid" : codes[codes.length - 1];
    if ("typeMismatch".equals(key)) {
      return messages.issue("typeMismatch");
    }
    return messages.issue(key);
  }

  private String issueText(ConstraintDescriptor<?> descriptor) {
    String key = descriptor.getAnnotation().annotationType().getSimpleName();
    Map<String, Object> attributes =
        descriptor.getAttributes().entrySet().stream()
            .filter(a -> MESSAGE_ATTRIBUTES.contains(a.getKey()))
            .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    return messages.issue(key, attributes);
  }

  private static String lastNode(ConstraintViolation<?> violation) {
    String path = violation.getPropertyPath().toString();
    int dot = path.lastIndexOf('.');
    return dot < 0 ? path : path.substring(dot + 1);
  }

  private static String sqlState(Throwable e) {
    for (Throwable cause = e; cause != null; cause = cause.getCause()) {
      if (cause instanceof SQLException sql && sql.getSQLState() != null) {
        return sql.getSQLState();
      }
    }
    return null;
  }
}
