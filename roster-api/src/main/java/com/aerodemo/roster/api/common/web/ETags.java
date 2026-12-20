package com.aerodemo.roster.api.common.web;

import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.common.error.ErrorCode;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;

/**
 * Optimistic locking over HTTP (PRD 12): {@code ETag: "<version>"} on responses and a mandatory
 * {@code If-Match: "<version>"} on PUT, PATCH and DELETE.
 */
public final class ETags {

  public static final String IF_MATCH = HttpHeaders.IF_MATCH;

  /** {@code "3"}, also weak {@code W/"3"} and a bare {@code 3} for hand-written clients. */
  private static final Pattern VERSION = Pattern.compile("^(?:W/)?\"?(\\d{1,18})\"?$");

  private ETags() {}

  public static String of(long version) {
    return "\"" + version + "\"";
  }

  /**
   * Version the client expects.
   *
   * @throws ApiException PRECONDITION_REQUIRED without the header, VALIDATION_FAILED when it is not
   *     a version
   */
  public static long expectedVersion(String ifMatch) {
    if (ifMatch == null || ifMatch.isBlank()) {
      throw ApiException.of(ErrorCode.PRECONDITION_REQUIRED);
    }
    Matcher matcher = VERSION.matcher(ifMatch.trim());
    if (!matcher.matches()) {
      throw ApiException.invalid(IF_MATCH, "ifMatchInvalid");
    }
    return Long.parseLong(matcher.group(1));
  }

  /** Throws VERSION_CONFLICT with the current version when the client's copy is stale. */
  public static void check(long expected, long current) {
    if (expected != current) {
      throw ApiException.versionConflict(current);
    }
  }

  /** 200 with the body and its ETag. */
  public static <T extends Versioned> ResponseEntity<T> ok(T body) {
    return ResponseEntity.ok().eTag(of(body.version())).body(body);
  }

  /** Implemented by response DTOs of resources that carry a version. */
  public interface Versioned {
    long version();
  }
}
