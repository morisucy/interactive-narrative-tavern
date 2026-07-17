package com.intavern.generation;

import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/** Best-effort bridge from a persisted cancellation command to an in-flight provider call. */
@Component
public class GenerationExecutionRegistry {

  private final ConcurrentHashMap<String, GenerationCancellation> active = new ConcurrentHashMap<>();

  public GenerationCancellation register(String attemptId) {
    GenerationCancellation cancellation = new GenerationCancellation();
    GenerationCancellation existing = active.putIfAbsent(attemptId, cancellation);
    if (existing != null) {
      throw new IllegalStateException("Generation Attempt is already executing in this process");
    }
    return cancellation;
  }

  public void unregister(String attemptId, GenerationCancellation cancellation) {
    active.remove(attemptId, cancellation);
  }

  public void requestCancellation(String attemptId) {
    GenerationCancellation cancellation = active.get(attemptId);
    if (cancellation != null) {
      cancellation.requestCancellation();
    }
  }
}
