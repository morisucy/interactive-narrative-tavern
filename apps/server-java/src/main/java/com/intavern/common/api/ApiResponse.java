package com.intavern.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(
  String code,
  String message,
  T data,
  String traceId,
  long timestamp
) {
  public static <T> ApiResponse<T> ok(T data) {
    return ok(data, null);
  }

  public static <T> ApiResponse<T> ok(T data, String traceId) {
    return new ApiResponse<>("SUCCESS", "success", data, traceId, Instant.now().toEpochMilli());
  }

  public static ApiResponse<Void> failure(String code, String message, String traceId) {
    return new ApiResponse<>(code, message, null, traceId, Instant.now().toEpochMilli());
  }
}
