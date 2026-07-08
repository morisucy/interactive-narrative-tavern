package com.intavern.common.error;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
  VALIDATION_FAILED("请求参数不合法", HttpStatus.BAD_REQUEST),
  SYSTEM_INTERNAL_ERROR("系统内部错误", HttpStatus.INTERNAL_SERVER_ERROR);

  private final String message;
  private final HttpStatus status;

  ErrorCode(String message, HttpStatus status) {
    this.message = message;
    this.status = status;
  }

  public String message() {
    return message;
  }

  public HttpStatus status() {
    return status;
  }
}
