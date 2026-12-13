package com.adsync.common.error;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ErrorCode {
  VALIDATION_ERROR("VALIDATION_ERROR", "Request validation failed", HttpStatus.BAD_REQUEST),
  INVALID_REQUEST_BODY(
      "INVALID_REQUEST_BODY", "Request body must be valid JSON", HttpStatus.BAD_REQUEST),
  INVALID_CREDENTIALS("INVALID_CREDENTIALS", "Invalid credentials", HttpStatus.UNAUTHORIZED),
  UNAUTHORIZED("UNAUTHORIZED", "A valid access token is required", HttpStatus.UNAUTHORIZED),
  FORBIDDEN("FORBIDDEN", "You do not have permission", HttpStatus.FORBIDDEN);

  private final String code;
  private final String message;
  private final HttpStatus httpStatus;
}
