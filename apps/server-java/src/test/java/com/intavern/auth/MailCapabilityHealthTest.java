package com.intavern.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class MailCapabilityHealthTest {

  private static final Instant STARTED_AT = Instant.parse("2026-07-22T06:00:00Z");

  @Test
  void disabledMailStartsDegradedBecauseItIsNotConfigured() {
    MailCapabilityHealth health = MailCapabilityHealth.disabled(STARTED_AT);

    assertThat(health.snapshot()).isEqualTo(new MailCapabilityHealth.MailHealthSnapshot(
      MailCapabilityHealth.Status.DEGRADED,
      MailCapabilityHealth.Reason.NOT_CONFIGURED,
      STARTED_AT
    ));
  }

  @Test
  void enabledMailRemainsUnknownUntilARealDeliveryCompletes() {
    MailCapabilityHealth health = MailCapabilityHealth.enabled(STARTED_AT);

    assertThat(health.snapshot()).isEqualTo(new MailCapabilityHealth.MailHealthSnapshot(
      MailCapabilityHealth.Status.UNKNOWN,
      MailCapabilityHealth.Reason.NOT_OBSERVED,
      STARTED_AT
    ));
  }

  @Test
  void deliveryOutcomesMoveTheCapabilityBetweenUpAndDegraded() {
    MailCapabilityHealth health = MailCapabilityHealth.enabled(STARTED_AT);
    Instant sentAt = STARTED_AT.plusSeconds(5);
    Instant failedAt = STARTED_AT.plusSeconds(10);

    health.recordDeliverySucceeded(sentAt);
    assertThat(health.snapshot()).isEqualTo(new MailCapabilityHealth.MailHealthSnapshot(
      MailCapabilityHealth.Status.UP,
      MailCapabilityHealth.Reason.DELIVERY_SUCCEEDED,
      sentAt
    ));

    health.recordDeliveryFailed(failedAt);
    assertThat(health.snapshot()).isEqualTo(new MailCapabilityHealth.MailHealthSnapshot(
      MailCapabilityHealth.Status.DEGRADED,
      MailCapabilityHealth.Reason.DELIVERY_FAILED,
      failedAt
    ));
  }

  @Test
  void anOlderObservationCannotOverwriteANewerOutcome() {
    MailCapabilityHealth health = MailCapabilityHealth.enabled(STARTED_AT);
    Instant newer = STARTED_AT.plusSeconds(10);

    health.recordDeliverySucceeded(newer);
    health.recordDeliveryFailed(STARTED_AT.plusSeconds(5));

    assertThat(health.snapshot()).isEqualTo(new MailCapabilityHealth.MailHealthSnapshot(
      MailCapabilityHealth.Status.UP,
      MailCapabilityHealth.Reason.DELIVERY_SUCCEEDED,
      newer
    ));
  }
}
