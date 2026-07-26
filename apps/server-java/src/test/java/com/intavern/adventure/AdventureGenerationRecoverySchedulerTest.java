package com.intavern.adventure;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.intavern.config.RuntimeJobGate;
import com.intavern.config.RuntimeRoleProperties;
import com.intavern.config.RuntimeRoleProperties.RuntimeRole;
import com.intavern.quota.QuotaService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class AdventureGenerationRecoverySchedulerTest {

  private static final Instant NOW = Instant.parse("2026-07-23T00:00:00Z");

  @Test
  void apiRuntimeDoesNotRunGenerationRecoveryWork() {
    AdventureGenerationJobRunner runner = mock(AdventureGenerationJobRunner.class);
    QuotaService quotaService = mock(QuotaService.class);
    AdventureGenerationRecoveryScheduler scheduler = scheduler(RuntimeRole.API, runner, quotaService);

    scheduler.recoverScheduled();

    verifyNoInteractions(runner, quotaService);
  }

  @Test
  void combinedRuntimeRunsGenerationRecoveryWork() {
    AdventureGenerationJobRunner runner = mock(AdventureGenerationJobRunner.class);
    QuotaService quotaService = mock(QuotaService.class);
    AdventureGenerationRecoveryScheduler scheduler = scheduler(RuntimeRole.COMBINED, runner, quotaService);

    scheduler.recoverScheduled();

    verify(quotaService).reconcileExpiredReservation(NOW);
    verify(runner).recoverOneAt(NOW);
  }

  @Test
  void workerRuntimeRunsGenerationRecoveryWork() {
    AdventureGenerationJobRunner runner = mock(AdventureGenerationJobRunner.class);
    QuotaService quotaService = mock(QuotaService.class);
    AdventureGenerationRecoveryScheduler scheduler = scheduler(RuntimeRole.WORKER, runner, quotaService);

    scheduler.recoverScheduled();

    verify(quotaService).reconcileExpiredReservation(NOW);
    verify(runner).recoverOneAt(NOW);
  }

  private AdventureGenerationRecoveryScheduler scheduler(
    RuntimeRole role,
    AdventureGenerationJobRunner runner,
    QuotaService quotaService
  ) {
    RuntimeJobGate gate = new RuntimeJobGate(new RuntimeRoleProperties(role));
    return new AdventureGenerationRecoveryScheduler(
      runner,
      Clock.fixed(NOW, ZoneOffset.UTC),
      quotaService,
      gate
    );
  }
}
