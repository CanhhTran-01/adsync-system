package com.adsync.common.api;

import com.adsync.common.error.ErrorCode;
import java.time.Instant;
import java.util.List;

public record ApiError(
    Instant timestamp,
    int status,
    String code,
    String message,
    List<FieldError> details,
    String path) {

  public static ApiError of(ErrorCode errorCode, String path) {
    return of(errorCode, path, List.of());
  }

  public static ApiError of(ErrorCode errorCode, String path, List<FieldError> details) {
    return new ApiError(
        Instant.now(),
        errorCode.getHttpStatus().value(),
        errorCode.getCode(),
        errorCode.getMessage(),
        details,
        path);
  }

  public record FieldError(String field, String message) {}
}
