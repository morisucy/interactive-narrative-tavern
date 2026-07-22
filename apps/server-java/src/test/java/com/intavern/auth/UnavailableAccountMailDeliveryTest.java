package com.intavern.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailException;

class UnavailableAccountMailDeliveryTest {

  @Test
  void disabledDeliveryFailsWithoutDisclosingMessageSecrets() {
    Instant now = Instant.parse("2026-07-22T06:00:00Z");
    MailCapabilityHealth health = MailCapabilityHealth.disabled(now);
    AccountMailDelivery delivery = new UnavailableAccountMailDelivery(
      health, Clock.fixed(now.plusSeconds(1), ZoneOffset.UTC)
    );
    String recipient = "private@example.com";
    String token = "private-token";

    assertThatThrownBy(() -> delivery.deliver(new AccountMailDeliveryCommand(
      "delivery-1",
      MailDeliveryPurpose.EMAIL_VERIFICATION,
      recipient,
      token,
      now.plusSeconds(1_800)
    )))
      .isInstanceOf(MailException.class)
      .hasMessage("Account mail delivery is not configured")
      .hasNoCause()
      .hasMessageNotContainingAny(recipient, token);

    assertThat(health.snapshot().status()).isEqualTo(MailCapabilityHealth.Status.DEGRADED);
    assertThat(health.snapshot().reason()).isEqualTo(MailCapabilityHealth.Reason.NOT_CONFIGURED);
    assertThat(health.snapshot().observedAt()).isEqualTo(now.plusSeconds(1));
  }
}
