package com.intavern.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(
  String code,
  String message,
  T data,
  String traceId,
  long timestamp
) {
}
