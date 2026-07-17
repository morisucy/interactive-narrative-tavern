package com.intavern.common.api;

import java.time.Clock;
import org.springframework.stereotype.Component;

@Component
public class ApiResponseFactory {

  private final Clock clock;

  public ApiResponseFactory(Clock clock) {
    this.clock = clock;
  }

  public <T> ApiResponse<T> ok(T data, String traceId) {
    return new ApiResponse<>("SUCCESS", "success", data, traceId, clock.millis());
  }

  public ApiResponse<Void> failure(String code, String message, String traceId) {
    return new ApiResponse<>(code, message, null, traceId, clock.millis());
  }

  public <T> ApiResponse<T> failure(String code, String message, T data, String traceId) {
    return new ApiResponse<>(code, message, data, traceId, clock.millis());
  }
}
