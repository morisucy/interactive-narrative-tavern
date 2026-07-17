package com.intavern.adventure;

public enum ProviderRequestStatus {
  PLANNED,
  STARTED,
  RECEIVED,
  ACCEPTED,
  FAILED,
  TIMED_OUT,
  INVALID_OUTPUT,
  CANCELLED,
  ABANDONED;

  public static ProviderRequestStatus fromPersistence(String value) {
    return valueOf(value);
  }

  public boolean isFinished() {
    return switch (this) {
      case FAILED, TIMED_OUT, INVALID_OUTPUT, ABANDONED -> true;
      default -> false;
    };
  }
}
