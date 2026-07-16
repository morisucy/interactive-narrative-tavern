package com.intavern.config;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

public final class ControllableClock extends Clock {

  private final ZoneId zone;
  private final AtomicReference<Instant> controlledInstant = new AtomicReference<>();

  public ControllableClock(ZoneId zone) {
    this.zone = Objects.requireNonNull(zone, "zone");
  }

  public void freeze(Instant instant) {
    controlledInstant.set(Objects.requireNonNull(instant, "instant"));
  }

  public void reset() {
    controlledInstant.set(null);
  }

  public boolean isControlled() {
    return controlledInstant.get() != null;
  }

  @Override
  public ZoneId getZone() {
    return zone;
  }

  @Override
  public Clock withZone(ZoneId requestedZone) {
    ControllableClock clock = new ControllableClock(requestedZone);
    Instant current = controlledInstant.get();
    if (current != null) {
      clock.freeze(current);
    }
    return clock;
  }

  @Override
  public Instant instant() {
    Instant current = controlledInstant.get();
    return current == null ? Instant.now() : current;
  }
}
