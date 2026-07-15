package com.intavern.generation;

import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

public final class GenerationCancellation {

  private final AtomicBoolean cancellationRequested = new AtomicBoolean(false);
  private final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();

  public boolean isCancellationRequested() {
    return cancellationRequested.get();
  }

  public void requestCancellation() {
    if (!cancellationRequested.compareAndSet(false, true)) {
      return;
    }
    listeners.forEach(Runnable::run);
    listeners.clear();
  }

  public void onCancellation(Runnable listener) {
    Objects.requireNonNull(listener, "listener");
    if (cancellationRequested.get()) {
      listener.run();
      return;
    }
    listeners.add(listener);
    if (cancellationRequested.get() && listeners.remove(listener)) {
      listener.run();
    }
  }
}
