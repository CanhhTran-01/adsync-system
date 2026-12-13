package com.adsync.common.api;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

@RestControllerAdvice
class ApiExceptionHandler {
  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<ApiError> validationFailed(
      MethodArgumentNotValidException error, HttpServletRequest request) {
    // Chỉ trả tên trường và thông báo, tránh đưa giá trị mật khẩu vào phản hồi.
    var details =
        error.getBindingResult().getFieldErrors().stream()
            .map(field -> new ApiError.FieldError(field.getField(), field.getDefaultMessage()))
            .toList();
    return respond(ApiError.of(ErrorCode.VALIDATION_ERROR, request.getRequestURI(), details));
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  ResponseEntity<ApiError> invalidBody(HttpServletRequest request) {
    return respond(ApiError.of(ErrorCode.INVALID_REQUEST_BODY, request.getRequestURI()));
  }

  @ExceptionHandler({
    HandlerMethodValidationException.class,
    MethodArgumentTypeMismatchException.class,
    MissingServletRequestPartException.class
  })
  ResponseEntity<ApiError> invalidParameter(HttpServletRequest request) {
    return respond(ApiError.of(ErrorCode.VALIDATION_ERROR, request.getRequestURI()));
  }

  @ExceptionHandler(MaxUploadSizeExceededException.class)
  ResponseEntity<ApiError> uploadTooLarge(HttpServletRequest request) {
    return respond(ApiError.of(ErrorCode.MEDIA_TOO_LARGE, request.getRequestURI()));
  }

  @ExceptionHandler(AppException.class)
  ResponseEntity<ApiError> applicationError(AppException error, HttpServletRequest request) {
    return respond(ApiError.of(error.getErrorCode(), request.getRequestURI()));
  }

  private static ResponseEntity<ApiError> respond(ApiError error) {
    return ResponseEntity.status(error.status()).body(error);
  }
}
