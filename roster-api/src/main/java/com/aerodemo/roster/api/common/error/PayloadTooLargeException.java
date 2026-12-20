package com.aerodemo.roster.api.common.error;

import java.io.IOException;

/**
 * Thrown while reading a request body that grows past {@code roster.http.max-request-body} without
 * announcing its length; surfaces as 413 PAYLOAD_TOO_LARGE.
 */
public class PayloadTooLargeException extends IOException {

  public PayloadTooLargeException(long limit) {
    super("Request body exceeds " + limit + " bytes");
  }
}
