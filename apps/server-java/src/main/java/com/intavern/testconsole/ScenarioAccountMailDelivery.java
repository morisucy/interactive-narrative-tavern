package com.intavern.testconsole;

import com.intavern.auth.AccountMailDelivery;
import com.intavern.auth.AccountMailDeliveryCommand;
import com.intavern.auth.MailCapabilityHealth;
import com.intavern.auth.MailDeliveryFailure;
import com.intavern.auth.MailDeliveryFailureClass;
import java.time.Clock;
import java.util.Objects;

/** Applies one-shot local/test mail failures before delegating to the configured adapter. */
public class ScenarioAccountMailDelivery implements AccountMailDelivery {

  private final AccountMailDelivery delegate;
  private final TestScenarioRegistry scenarios;
  private final TestConsoleAvailability availability;
  private final MailCapabilityHealth health;
  private final Clock clock;

  public ScenarioAccountMailDelivery(
    AccountMailDelivery delegate,
    TestScenarioRegistry scenarios,
    TestConsoleAvailability availability,
    MailCapabilityHealth health,
    Clock clock
  ) {
    this.delegate = Objects.requireNonNull(delegate, "delegate");
    this.scenarios = Objects.requireNonNull(scenarios, "scenarios");
    this.availability = Objects.requireNonNull(availability, "availability");
    this.health = Objects.requireNonNull(health, "health");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public void deliver(AccountMailDeliveryCommand command) {
    if (!availability.available()) {
      delegate.deliver(command);
      return;
    }

    Objects.requireNonNull(command, "command");
    String accountScope = "account:" + Objects.requireNonNull(command.accountId(), "accountId");
    TestScenarioActivation activation = scenarios.consumeMailFailureActivation(accountScope);
    if (activation != null) {
      health.recordDeliveryFailed(clock.instant());
      throw failureFor(activation.code());
    }
    delegate.deliver(command);
  }

  private MailDeliveryFailure failureFor(TestScenarioCode code) {
    return switch (code) {
      case MAIL_TRANSIENT_FAILURE -> new MailDeliveryFailure(
        MailDeliveryFailureClass.TRANSIENT,
        "TEST_MAIL_TRANSIENT"
      );
      case MAIL_PERMANENT_FAILURE -> new MailDeliveryFailure(
        MailDeliveryFailureClass.PERMANENT,
        "TEST_MAIL_PERMANENT"
      );
      case MAIL_INDETERMINATE -> new MailDeliveryFailure(
        MailDeliveryFailureClass.INDETERMINATE,
        "TEST_MAIL_INDETERMINATE"
      );
      default -> throw new IllegalArgumentException("Unsupported mail failure scenario");
    };
  }
}
