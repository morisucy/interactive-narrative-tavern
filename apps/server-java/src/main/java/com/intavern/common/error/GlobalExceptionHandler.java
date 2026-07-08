package com.intavern.common.error;

import com.intavern.common.api.ApiResponse;
import com.intavern.common.web.TraceIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

  @ExceptionHandler(BusinessException.class)
  public ResponseEntity<ApiResponse<Void>> handleBusinessException(
    BusinessException exception,
    HttpServletRequest request
  ) {
    ErrorCode code = exception.errorCode();
    return ResponseEntity
      .status(code.status())
      .body(ApiResponse.failure(code.name(), code.message(), traceId(request)));
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ApiResponse<Void>> handleValidationException(
    MethodArgumentNotValidException exception,
    HttpServletRequest request
  ) {
    ErrorCode code = ErrorCode.VALIDATION_FAILED;
    return ResponseEntity
      .status(code.status())
      .body(ApiResponse.failure(code.name(), code.message(), traceId(request)));
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<ApiResponse<Void>> handleUnexpectedException(
    Exception exception,
    HttpServletRequest request
  ) {
    ErrorCode code = ErrorCode.SYSTEM_INTERNAL_ERROR;
    return ResponseEntity
      .status(code.status())
      .body(ApiResponse.failure(code.name(), code.message(), traceId(request)));
  }

  private String traceId(HttpServletRequest request) {
    Object traceId = request.getAttribute(TraceIdFilter.MDC_KEY);
    return traceId instanceof String value ? value : "unknown";
  }
}
