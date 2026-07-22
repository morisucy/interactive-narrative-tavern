package com.intavern.auth;

import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/** In-process observation of the optional Account mail capability. */
public class MailCapabilityHealth {

  public enum Status {
    UNKNOWN,
    UP,
    DEGRADED
  }

  public enum Reason {
    NOT_OBSERVED,
    NOT_CONFIGURED,
    DELIVERY_SUCCEEDED,
    DELIVERY_FAILED
  }

  public record MailHealthSnapshot(
    Status status,
    Reason reason,
    Instant observedAt
  ) {
  }

  private final AtomicReference<MailHealthSnapshot> current;

  protected MailCapabilityHealth(MailHealthSnapshot initial) {
    current = new AtomicReference<>(initial);
  }

  public static MailCapabilityHealth enabled(Instant observedAt) {
    return new MailCapabilityHealth(new MailHealthSnapshot(
      Status.UNKNOWN,
      Reason.NOT_OBSERVED,
      Objects.requireNonNull(observedAt, "observedAt")
    ));
  }

  public static MailCapabilityHealth disabled(Instant observedAt) {
    return new MailCapabilityHealth(new MailHealthSnapshot(
      Status.DEGRADED,
      Reason.NOT_CONFIGURED,
      Objects.requireNonNull(observedAt, "observedAt")
    ));
  }

  public MailHealthSnapshot snapshot() {
    return current.get();
  }

  public void recordDeliverySucceeded(Instant observedAt) {
    observe(Status.UP, Reason.DELIVERY_SUCCEEDED, observedAt);
  }

  public void recordDeliveryFailed(Instant observedAt) {
    observe(Status.DEGRADED, Reason.DELIVERY_FAILED, observedAt);
  }

  public void recordNotConfigured(Instant observedAt) {
    observe(Status.DEGRADED, Reason.NOT_CONFIGURED, observedAt);
  }

  private void observe(Status status, Reason reason, Instant observedAt) {
    MailHealthSnapshot replacement = new MailHealthSnapshot(
      Objects.requireNonNull(status, "status"),
      Objects.requireNonNull(reason, "reason"),
      Objects.requireNonNull(observedAt, "observedAt")
    );
    while (true) {
      MailHealthSnapshot existing = current.get();
      if (observedAt.isBefore(existing.observedAt())) {
        return;
      }
      if (current.compareAndSet(existing, replacement)) {
        return;
      }
    }
  }
}
