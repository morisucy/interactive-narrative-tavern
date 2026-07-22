package com.intavern.common.error;

import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.exception.NotPermissionException;
import cn.dev33.satoken.exception.NotRoleException;
import com.intavern.common.api.ApiResponse;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.web.TraceIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

  private static final Logger LOGGER = LoggerFactory.getLogger(GlobalExceptionHandler.class);
  private final ApiResponseFactory responses;

  public GlobalExceptionHandler(ApiResponseFactory responses) {
    this.responses = responses;
  }

  @ExceptionHandler(BusinessException.class)
  public ResponseEntity<ApiResponse<Object>> handleBusinessException(
    BusinessException exception,
    HttpServletRequest request
  ) {
    ErrorCode code = exception.errorCode();
    return ResponseEntity
      .status(code.status())
      .body(responses.failure(code.name(), code.message(), exception.data(), traceId(request)));
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ApiResponse<Void>> handleValidationException(
    MethodArgumentNotValidException exception,
    HttpServletRequest request
  ) {
    ErrorCode code = ErrorCode.VALIDATION_FAILED;
    return ResponseEntity
      .status(code.status())
      .body(responses.failure(code.name(), code.message(), traceId(request)));
  }

  @ExceptionHandler(MissingServletRequestParameterException.class)
  public ResponseEntity<ApiResponse<Void>> handleMissingRequestParameter(
    MissingServletRequestParameterException exception,
    HttpServletRequest request
  ) {
    ErrorCode code = ErrorCode.VALIDATION_FAILED;
    return ResponseEntity
      .status(code.status())
      .body(responses.failure(code.name(), code.message(), traceId(request)));
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ResponseEntity<ApiResponse<Void>> handleUnreadableRequest(
    HttpMessageNotReadableException exception,
    HttpServletRequest request
  ) {
    ErrorCode code = ErrorCode.VALIDATION_FAILED;
    return ResponseEntity
      .status(code.status())
      .body(responses.failure(code.name(), code.message(), traceId(request)));
  }

  @ExceptionHandler(NotLoginException.class)
  public ResponseEntity<ApiResponse<Void>> handleNotLoginException(
    NotLoginException exception,
    HttpServletRequest request
  ) {
    ErrorCode code = ErrorCode.UNAUTHORIZED;
    return ResponseEntity
      .status(code.status())
      .body(responses.failure(code.name(), code.message(), traceId(request)));
  }

  @ExceptionHandler({NotPermissionException.class, NotRoleException.class})
  public ResponseEntity<ApiResponse<Void>> handleForbiddenSaTokenException(
    RuntimeException exception,
    HttpServletRequest request
  ) {
    ErrorCode code = ErrorCode.FORBIDDEN;
    return ResponseEntity
      .status(code.status())
      .body(responses.failure(code.name(), code.message(), traceId(request)));
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<ApiResponse<Void>> handleUnexpectedException(
    Exception exception,
    HttpServletRequest request,
    HttpServletResponse response
  ) {
    if (response.isCommitted() && isEventStream(response)) {
      LOGGER.debug(
        "SSE response closed after commit traceId={} failure={}",
        traceId(request),
        exception.toString()
      );
      return null;
    }
    ErrorCode code = ErrorCode.SYSTEM_INTERNAL_ERROR;
    LOGGER.error("Unhandled request failure traceId={}", traceId(request), exception);
    return ResponseEntity
      .status(code.status())
      .body(responses.failure(code.name(), code.message(), traceId(request)));
  }

  private boolean isEventStream(HttpServletResponse response) {
    String contentType = response.getContentType();
    return contentType != null && contentType.startsWith("text/event-stream");
  }

  private String traceId(HttpServletRequest request) {
    Object traceId = request.getAttribute(TraceIdFilter.MDC_KEY);
    return traceId instanceof String value ? value : "unknown";
  }
}
