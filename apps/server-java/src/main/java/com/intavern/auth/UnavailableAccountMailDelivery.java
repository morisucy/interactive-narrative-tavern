package com.intavern.auth;

import java.time.Clock;
import java.util.Objects;
import org.springframework.mail.MailSendException;

/** Fail-closed adapter used when Account mail has not been configured. */
public class UnavailableAccountMailDelivery implements AccountMailDelivery {

  private final MailCapabilityHealth health;
  private final Clock clock;

  public UnavailableAccountMailDelivery(MailCapabilityHealth health, Clock clock) {
    this.health = Objects.requireNonNull(health, "health");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public void deliver(AccountMailDeliveryCommand command) {
    health.recordNotConfigured(clock.instant());
    throw new MailSendException("Account mail delivery is not configured");
  }
}
