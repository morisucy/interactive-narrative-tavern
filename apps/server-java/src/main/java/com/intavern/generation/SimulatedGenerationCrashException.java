package com.intavern.generation;

public final class SimulatedGenerationCrashException extends RuntimeException {

  public SimulatedGenerationCrashException(String boundary) {
    super("Simulated Generation worker crash at " + boundary);
  }
}
