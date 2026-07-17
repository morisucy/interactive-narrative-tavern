package com.intavern.adventure;

public enum GenerationAttemptStatus {
  STARTED,
  SUCCEEDED,
  FAILED,
  TIMED_OUT,
  INVALID_OUTPUT,
  CANCELLED;

  public static GenerationAttemptStatus fromPersistence(String value) {
    return valueOf(value);
  }

  public boolean isTerminal() {
    return this != STARTED;
  }
}
