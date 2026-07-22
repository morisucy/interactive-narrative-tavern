package com.intavern.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.mail.Address;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Properties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

class SmtpAccountMailDeliveryTest {

  private static final Instant STARTED_AT = Instant.parse("2026-07-22T06:00:00Z");
  private static final Instant OBSERVED_AT = Instant.parse("2026-07-22T06:05:00Z");
  private static final String RECIPIENT = "player@example.com";

  private JavaMailSender mailSender;
  private MailCapabilityHealth health;
  private SmtpAccountMailDelivery delivery;

  @BeforeEach
  void setUp() {
    mailSender = Mockito.mock(JavaMailSender.class);
    when(mailSender.createMimeMessage()).thenReturn(
      new MimeMessage(Session.getInstance(new Properties()))
    );
    health = MailCapabilityHealth.enabled(STARTED_AT);
    delivery = new SmtpAccountMailDelivery(
      mailSender,
      "https://tavern.example/",
      "no-reply@tavern.example",
      "Interactive Tavern, Inc.",
      health,
      Clock.fixed(OBSERVED_AT, ZoneOffset.UTC)
    );
  }

  @Test
  void verificationMailUsesAnEncodedFragmentToken() throws Exception {
    delivery.deliver(command(MailDeliveryPurpose.EMAIL_VERIFICATION, "verify+a/b=c"));

    MimeMessage message = sentMessage();
    InternetAddress sender = (InternetAddress) message.getFrom()[0];
    assertThat(sender.getAddress()).isEqualTo("no-reply@tavern.example");
    assertThat(sender.getPersonal()).isEqualTo("Interactive Tavern, Inc.");
    assertThat(message.getAllRecipients()).extracting(Address::toString).containsExactly(RECIPIENT);
    assertThat(message.getContent().toString()).contains(
      "https://tavern.example/verify-email#token=verify%2Ba%2Fb%3Dc"
    );
    assertThat(health.snapshot().status()).isEqualTo(MailCapabilityHealth.Status.UP);
    assertThat(health.snapshot().observedAt()).isEqualTo(OBSERVED_AT);
  }

  @Test
  void passwordResetMailUsesItsOwnPurposeSpecificFragment() throws Exception {
    delivery.deliver(command(MailDeliveryPurpose.PASSWORD_RESET, "reset+a/b=c"));

    assertThat(sentMessage().getContent().toString()).contains(
      "https://tavern.example/reset-password#token=reset%2Ba%2Fb%3Dc"
    );
  }

  @Test
  void providerFailureIsSanitizedAndDegradesOnlyTheMailCapability() {
    String rawToken = "secret-reset-token";
    String credential = "smtp-password";
    doThrow(new MailSendException(
      "provider rejected " + RECIPIENT + " token=" + rawToken + " password=" + credential
    )).when(mailSender).send(Mockito.any(MimeMessage.class));

    assertThatThrownBy(() -> delivery.deliver(command(MailDeliveryPurpose.PASSWORD_RESET, rawToken)))
      .isInstanceOf(MailException.class)
      .hasMessage("Account mail delivery failed")
      .hasNoCause()
      .hasMessageNotContainingAny(RECIPIENT, rawToken, credential);

    assertThat(health.snapshot()).isEqualTo(new MailCapabilityHealth.MailHealthSnapshot(
      MailCapabilityHealth.Status.DEGRADED,
      MailCapabilityHealth.Reason.DELIVERY_FAILED,
      OBSERVED_AT
    ));
    assertThat(health.snapshot().toString()).doesNotContain(RECIPIENT, rawToken, credential);
  }

  private AccountMailDeliveryCommand command(MailDeliveryPurpose purpose, String token) {
    return new AccountMailDeliveryCommand(
      "delivery-1", purpose, RECIPIENT, token, OBSERVED_AT.plusSeconds(1_800)
    );
  }

  private MimeMessage sentMessage() {
    ArgumentCaptor<MimeMessage> message = ArgumentCaptor.forClass(MimeMessage.class);
    verify(mailSender).send(message.capture());
    return message.getValue();
  }
}
