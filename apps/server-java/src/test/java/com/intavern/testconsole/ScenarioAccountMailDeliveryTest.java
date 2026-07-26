package com.intavern.testconsole;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.intavern.auth.AccountMailDelivery;
import com.intavern.auth.AccountMailDeliveryCommand;
import com.intavern.auth.MailCapabilityHealth;
import com.intavern.auth.MailDeliveryFailure;
import com.intavern.auth.MailDeliveryFailureClass;
import com.intavern.auth.MailDeliveryPurpose;
import com.intavern.config.ControllableClock;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ScenarioAccountMailDeliveryTest {

  private static final Instant NOW = Instant.parse("2026-07-22T00:00:00Z");
  private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

  @Test
  void mapsEachOneShotScenarioToItsStableFailure() {
    TestScenarioRegistry scenarios = registry(Instant::now);
    AccountMailDelivery delegate = mock(AccountMailDelivery.class);
    TestConsoleAvailability availability = available(true);
    MailCapabilityHealth health = MailCapabilityHealth.enabled(NOW);
    ScenarioAccountMailDelivery delivery = new ScenarioAccountMailDelivery(
      delegate,
      scenarios,
      availability,
      health,
      CLOCK
    );
    AccountMailDeliveryCommand command = command("account-1");

    for (ExpectedFailure expected : List.of(
      new ExpectedFailure(
        TestScenarioCode.MAIL_TRANSIENT_FAILURE,
        MailDeliveryFailureClass.TRANSIENT,
        "TEST_MAIL_TRANSIENT"
      ),
      new ExpectedFailure(
        TestScenarioCode.MAIL_PERMANENT_FAILURE,
        MailDeliveryFailureClass.PERMANENT,
        "TEST_MAIL_PERMANENT"
      ),
      new ExpectedFailure(
        TestScenarioCode.MAIL_INDETERMINATE,
        MailDeliveryFailureClass.INDETERMINATE,
        "TEST_MAIL_INDETERMINATE"
      )
    )) {
      scenarios.activate(expected.code(), "account:account-1", 60, Map.of());

      MailDeliveryFailure failure = catchThrowableOfType(
        () -> delivery.deliver(command),
        MailDeliveryFailure.class
      );

      assertThat(failure.failureClass()).isEqualTo(expected.failureClass());
      assertThat(failure.errorCode()).isEqualTo(expected.errorCode());
      assertThat(health.snapshot()).isEqualTo(new MailCapabilityHealth.MailHealthSnapshot(
        MailCapabilityHealth.Status.DEGRADED,
        MailCapabilityHealth.Reason.DELIVERY_FAILED,
        NOW
      ));
      assertThat(scenarios.active()).isEmpty();
    }
    verifyNoInteractions(delegate);
  }

  @Test
  void exactFailurePrecedesGlobalAndEachScenarioIsConsumedOnce() {
    TestScenarioRegistry scenarios = registry(Instant::now);
    scenarios.activate(TestScenarioCode.MAIL_TRANSIENT_FAILURE, "global", 60, Map.of());
    scenarios.activate(TestScenarioCode.MAIL_PERMANENT_FAILURE, "account:account-1", 60, Map.of());
    AccountMailDelivery delegate = mock(AccountMailDelivery.class);
    MailCapabilityHealth health = MailCapabilityHealth.enabled(NOW);
    ScenarioAccountMailDelivery delivery = new ScenarioAccountMailDelivery(
      delegate,
      scenarios,
      available(true),
      health,
      CLOCK
    );
    AccountMailDeliveryCommand command = command("account-1");

    MailDeliveryFailure exact = catchThrowableOfType(
      () -> delivery.deliver(command),
      MailDeliveryFailure.class
    );
    MailDeliveryFailure global = catchThrowableOfType(
      () -> delivery.deliver(command),
      MailDeliveryFailure.class
    );
    delivery.deliver(command);

    assertThat(exact.failureClass()).isEqualTo(MailDeliveryFailureClass.PERMANENT);
    assertThat(global.failureClass()).isEqualTo(MailDeliveryFailureClass.TRANSIENT);
    assertThat(health.snapshot().reason()).isEqualTo(MailCapabilityHealth.Reason.DELIVERY_FAILED);
    verify(delegate).deliver(command);
  }

  @Test
  void unavailableTestConsoleDelegatesWithoutConsumingTheScenario() {
    TestScenarioRegistry scenarios = registry(Instant::now);
    scenarios.activate(TestScenarioCode.MAIL_TRANSIENT_FAILURE, "account:account-1", 60, Map.of());
    AccountMailDelivery delegate = mock(AccountMailDelivery.class);
    TestConsoleAvailability availability = mock(TestConsoleAvailability.class);
    when(availability.available()).thenReturn(false, true);
    MailCapabilityHealth health = MailCapabilityHealth.enabled(NOW);
    ScenarioAccountMailDelivery delivery = new ScenarioAccountMailDelivery(
      delegate,
      scenarios,
      availability,
      health,
      CLOCK
    );
    AccountMailDeliveryCommand command = command("account-1");

    delivery.deliver(command);
    assertThat(health.snapshot().reason()).isEqualTo(MailCapabilityHealth.Reason.NOT_OBSERVED);
    MailDeliveryFailure failure = catchThrowableOfType(
      () -> delivery.deliver(command),
      MailDeliveryFailure.class
    );

    assertThat(failure.failureClass()).isEqualTo(MailDeliveryFailureClass.TRANSIENT);
    verify(delegate).deliver(command);
    assertThat(scenarios.active()).isEmpty();
  }

  @Test
  void expiredScenarioDelegatesNormally() {
    MutableSystemTime systemTime = new MutableSystemTime(Instant.parse("2026-07-22T00:00:00Z"));
    TestScenarioRegistry scenarios = registry(systemTime);
    scenarios.activate(TestScenarioCode.MAIL_INDETERMINATE, "global", 30, Map.of());
    AccountMailDelivery delegate = mock(AccountMailDelivery.class);
    MailCapabilityHealth health = MailCapabilityHealth.enabled(NOW);
    ScenarioAccountMailDelivery delivery = new ScenarioAccountMailDelivery(
      delegate,
      scenarios,
      available(true),
      health,
      CLOCK
    );
    AccountMailDeliveryCommand command = command("account-1");
    systemTime.advance(Duration.ofSeconds(31));

    delivery.deliver(command);

    verify(delegate).deliver(command);
    assertThat(health.snapshot().reason()).isEqualTo(MailCapabilityHealth.Reason.NOT_OBSERVED);
    assertThat(scenarios.active()).isEmpty();
  }

  private TestScenarioRegistry registry(SystemTimeSource systemTime) {
    return new TestScenarioRegistry(
      300,
      systemTime,
      new ControllableClock(ZoneOffset.UTC)
    );
  }

  private TestConsoleAvailability available(boolean available) {
    TestConsoleAvailability availability = mock(TestConsoleAvailability.class);
    when(availability.available()).thenReturn(available);
    return availability;
  }

  private AccountMailDeliveryCommand command(String accountId) {
    return new AccountMailDeliveryCommand(
      "delivery-1",
      accountId,
      MailDeliveryPurpose.EMAIL_VERIFICATION,
      "token-1",
      "player@example.com",
      "raw-token",
      Instant.parse("2026-07-22T01:00:00Z")
    );
  }

  private record ExpectedFailure(
    TestScenarioCode code,
    MailDeliveryFailureClass failureClass,
    String errorCode
  ) {
  }

  private static final class MutableSystemTime implements SystemTimeSource {

    private Instant now;

    private MutableSystemTime(Instant now) {
      this.now = now;
    }

    @Override
    public Instant instant() {
      return now;
    }

    private void advance(Duration duration) {
      now = now.plus(duration);
    }
  }
}
