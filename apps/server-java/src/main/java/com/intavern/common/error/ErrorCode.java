package com.intavern.common.error;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
  BAD_REQUEST("请求参数不合法", HttpStatus.BAD_REQUEST),
  UNAUTHORIZED("未登录或登录已过期", HttpStatus.UNAUTHORIZED),
  FORBIDDEN("无权访问该资源", HttpStatus.FORBIDDEN),
  STEP_UP_REQUIRED("需要重新验证身份", HttpStatus.FORBIDDEN),
  CONFLICT("资源状态冲突", HttpStatus.CONFLICT),
  NOT_FOUND("资源不存在", HttpStatus.NOT_FOUND),
  VALIDATION_FAILED("请求参数不合法", HttpStatus.BAD_REQUEST),
  VERIFICATION_TOKEN_INVALID("邮箱验证链接无效或已过期", HttpStatus.BAD_REQUEST),
  PASSWORD_RESET_TOKEN_INVALID("密码重置链接无效或已过期", HttpStatus.BAD_REQUEST),
  RATE_LIMITED("请求过于频繁，请稍后重试", HttpStatus.TOO_MANY_REQUESTS),
  QUOTA_EXCEEDED("当前配额不足", HttpStatus.TOO_MANY_REQUESTS),
  CAPABILITY_UNAVAILABLE("当前能力暂不可用", HttpStatus.SERVICE_UNAVAILABLE),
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
