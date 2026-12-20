package com.aerodemo.roster.api.common.docs;

import com.aerodemo.roster.api.common.error.ErrorCode;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Error codes an endpoint can return beyond the ones every endpoint shares, documented in OpenAPI
 * as ApiError responses grouped by HTTP status (PRD 12: "daftar kode galat" per endpoint).
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface ErrorResponses {

  ErrorCode[] value();
}
