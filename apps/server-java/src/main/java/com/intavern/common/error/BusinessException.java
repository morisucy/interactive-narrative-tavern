package com.intavern.common.error;

public class BusinessException extends RuntimeException {

  private final ErrorCode errorCode;
  private final Object data;

  public BusinessException(ErrorCode errorCode) {
    this(errorCode, null);
  }

  public BusinessException(ErrorCode errorCode, Object data) {
    super(errorCode.message());
    this.errorCode = errorCode;
    this.data = data;
  }

  public ErrorCode errorCode() {
    return errorCode;
  }

  public Object data() {
    return data;
  }
}
