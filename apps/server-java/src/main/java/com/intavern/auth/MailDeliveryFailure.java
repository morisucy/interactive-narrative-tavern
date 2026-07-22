package com.intavern.auth;

import java.util.Objects;

/** Sanitized Account mail failure that never retains the provider exception. */
public final class MailDeliveryFailure extends RuntimeException {

  private static final String MESSAGE = "Account mail delivery failed";

  private final MailDeliveryFailureClass failureClass;
  private final String errorCode;

  public MailDeliveryFailure(MailDeliveryFailureClass failureClass, String errorCode) {
    super(MESSAGE);
    this.failureClass = Objects.requireNonNull(failureClass, "failureClass");
    this.errorCode = requireStableErrorCode(errorCode);
  }

  public MailDeliveryFailureClass failureClass() {
    return failureClass;
  }

  public String errorCode() {
    return errorCode;
  }

  static String requireStableErrorCode(String value) {
    if (value == null || !value.matches("[A-Z][A-Z0-9_]*")) {
      throw new IllegalArgumentException("errorCode must be a stable identifier");
    }
    return value;
  }
}
