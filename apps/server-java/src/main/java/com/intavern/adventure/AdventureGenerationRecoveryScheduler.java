package com.intavern.adventure;

import com.intavern.config.RuntimeJobGate;
import com.intavern.quota.QuotaService;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
  name = "intavern.generation-recovery.scheduling-enabled",
  havingValue = "true",
  matchIfMissing = true
)
public class AdventureGenerationRecoveryScheduler {

  private static final Logger log = LoggerFactory.getLogger(AdventureGenerationRecoveryScheduler.class);

  private final AdventureGenerationJobRunner runner;
  private final Clock clock;
  private final QuotaService quotaService;
  private final RuntimeJobGate jobGate;

  public AdventureGenerationRecoveryScheduler(
    AdventureGenerationJobRunner runner,
    Clock clock,
    QuotaService quotaService,
    RuntimeJobGate jobGate
  ) {
    this.runner = runner;
    this.clock = clock;
    this.quotaService = quotaService;
    this.jobGate = jobGate;
  }

  @Scheduled(
    fixedDelayString = "${intavern.generation-recovery.poll-interval-ms:1000}",
    scheduler = "generationRecoveryTaskScheduler"
  )
  public void recoverScheduled() {
    if (!jobGate.allowsPersistentJobConsumption()) {
      return;
    }
    try {
      quotaService.reconcileExpiredReservation(clock.instant());
      runner.recoverOneAt(clock.instant());
    } catch (RuntimeException exception) {
      log.error("Generation Job recovery cycle failed", exception);
    }
  }
}
