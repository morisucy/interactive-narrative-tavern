package com.intavern.auth;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.intavern.config.MailJobRunnerProperties;
import com.intavern.config.RuntimeJobGate;
import com.intavern.config.RuntimeRoleProperties;
import com.intavern.config.RuntimeRoleProperties.RuntimeRole;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class AccountMailDeliveryRecoverySchedulerTest {

  @ParameterizedTest
  @EnumSource(RuntimeRole.class)
  void disabledRunnerNeverConsumesJobs(RuntimeRole role) {
    AccountMailDeliveryJobRunner runner = mock(AccountMailDeliveryJobRunner.class);
    AccountMailDeliveryRecoveryScheduler scheduler = scheduler(role, false, runner);

    scheduler.recoverScheduled();

    verifyNoInteractions(runner);
  }

  @Test
  void enabledApiRuntimeNeverConsumesJobs() {
    AccountMailDeliveryJobRunner runner = mock(AccountMailDeliveryJobRunner.class);
    AccountMailDeliveryRecoveryScheduler scheduler = scheduler(RuntimeRole.API, true, runner);

    scheduler.recoverScheduled();

    verifyNoInteractions(runner);
  }

  @ParameterizedTest
  @EnumSource(value = RuntimeRole.class, names = {"COMBINED", "WORKER"})
  void enabledConsumerRuntimePollsOncePerScheduledCycle(RuntimeRole role) {
    AccountMailDeliveryJobRunner runner = mock(AccountMailDeliveryJobRunner.class);
    AccountMailDeliveryRecoveryScheduler scheduler = scheduler(role, true, runner);

    scheduler.recoverScheduled();
    scheduler.recoverScheduled();

    verify(runner, times(2)).runOne();
  }

  private AccountMailDeliveryRecoveryScheduler scheduler(
    RuntimeRole role,
    boolean enabled,
    AccountMailDeliveryJobRunner runner
  ) {
    return new AccountMailDeliveryRecoveryScheduler(
      runner,
      new RuntimeJobGate(new RuntimeRoleProperties(role)),
      properties(enabled)
    );
  }

  private MailJobRunnerProperties properties(boolean enabled) {
    return new MailJobRunnerProperties(
      enabled,
      3,
      30_000,
      10_000,
      1_000,
      60_000,
      1_000,
      5_000
    );
  }
}
