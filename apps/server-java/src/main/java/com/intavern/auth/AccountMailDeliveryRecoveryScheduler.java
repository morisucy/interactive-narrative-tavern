package com.intavern.auth;

import com.intavern.config.MailJobRunnerProperties;
import com.intavern.config.RuntimeJobGate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class AccountMailDeliveryRecoveryScheduler {

  private static final Logger LOGGER = LoggerFactory.getLogger(AccountMailDeliveryRecoveryScheduler.class);

  private final AccountMailDeliveryJobRunner runner;
  private final RuntimeJobGate jobGate;
  private final MailJobRunnerProperties properties;

  public AccountMailDeliveryRecoveryScheduler(
    AccountMailDeliveryJobRunner runner,
    RuntimeJobGate jobGate,
    MailJobRunnerProperties properties
  ) {
    this.runner = runner;
    this.jobGate = jobGate;
    this.properties = properties;
  }

  @Scheduled(
    fixedDelayString = "${intavern.mail-job.runner.poll-interval-ms:1000}",
    scheduler = "accountMailRecoveryTaskScheduler"
  )
  public void recoverScheduled() {
    if (!properties.enabled() || !jobGate.allowsPersistentJobConsumption()) {
      return;
    }
    try {
      runner.runOne();
    } catch (RuntimeException exception) {
      LOGGER.error("Account Mail Delivery Job recovery cycle failed");
    }
  }
}
