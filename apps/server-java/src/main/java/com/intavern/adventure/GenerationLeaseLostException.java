package com.intavern.adventure;

public final class GenerationLeaseLostException extends RuntimeException {

  public GenerationLeaseLostException(String attemptId) {
    super("Generation Job lease was lost for Attempt " + attemptId);
  }
}
