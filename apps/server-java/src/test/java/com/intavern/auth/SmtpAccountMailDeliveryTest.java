package com.intavern.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.mail.Address;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.net.SocketTimeoutException;
import java.security.cert.CertificateException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Properties;
import javax.net.ssl.SSLHandshakeException;
import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
import org.eclipse.angus.mail.smtp.SMTPSenderFailedException;
import org.eclipse.angus.mail.util.MailConnectException;
import org.eclipse.angus.mail.util.SocketConnectException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.mail.MailAuthenticationException;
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
  void smtp4xxNestedInSpringFailedMessagesIsTransient() throws AddressException {
    SMTPSendFailedException smtpFailure = new SMTPSendFailedException(
      "DATA",
      451,
      providerMessage(),
      null,
      null,
      new Address[] {new InternetAddress(RECIPIENT)},
      null
    );

    assertFailure(
      new MailSendException(Map.of(new Object(), smtpFailure)),
      MailDeliveryFailureClass.TRANSIENT,
      "SMTP_TRANSIENT_REJECTION"
    );
  }

  @Test
  void smtp5xxNestedAsTheNextMessagingExceptionIsPermanent() throws Exception {
    MessagingException wrapper = new MessagingException(providerMessage());
    wrapper.setNextException(new SMTPAddressFailedException(
      new InternetAddress(RECIPIENT), "RCPT TO", 550, providerMessage()
    ));

    assertFailure(
      new MailSendException(providerMessage(), wrapper),
      MailDeliveryFailureClass.PERMANENT,
      "SMTP_RECIPIENT_REJECTED"
    );
  }

  @Test
  void authenticationFailureIsPermanent() {
    assertFailure(
      new MailAuthenticationException(
        providerMessage(), new AuthenticationFailedException(providerMessage())
      ),
      MailDeliveryFailureClass.PERMANENT,
      "SMTP_AUTHENTICATION_FAILED"
    );
  }

  @Test
  void explicitlyInvalidAddressIsPermanent() {
    assertFailure(
      new MailSendException(
        providerMessage(), new AddressException(providerMessage(), RECIPIENT)
      ),
      MailDeliveryFailureClass.PERMANENT,
      "SMTP_RECIPIENT_REJECTED"
    );
  }

  @Test
  void connectionPhaseTimeoutIsTransient() {
    assertFailure(
      new MailSendException(providerMessage(), connectionFailure()),
      MailDeliveryFailureClass.TRANSIENT,
      "SMTP_CONNECTIVITY_FAILURE"
    );
  }

  @Test
  void sender5xxIsAStableSenderRejection() throws AddressException {
    SMTPSenderFailedException smtpFailure = new SMTPSenderFailedException(
      new InternetAddress("no-reply@tavern.example"),
      "MAIL FROM",
      553,
      providerMessage()
    );

    assertFailure(
      new MailSendException(providerMessage(), smtpFailure),
      MailDeliveryFailureClass.PERMANENT,
      "SMTP_SENDER_REJECTED"
    );
  }

  @Test
  void generic5xxIsAStablePermanentRejection() {
    SMTPSendFailedException smtpFailure = new SMTPSendFailedException(
      "DATA",
      554,
      providerMessage(),
      null,
      null,
      null,
      null
    );

    assertFailure(
      new MailSendException(providerMessage(), smtpFailure),
      MailDeliveryFailureClass.PERMANENT,
      "SMTP_PERMANENT_REJECTION"
    );
  }

  @Test
  void tlsHandshakeFailureIsAStableConfigurationFailure() {
    SSLHandshakeException handshakeFailure = new SSLHandshakeException(providerMessage());
    handshakeFailure.initCause(new CertificateException(providerMessage()));
    MailConnectException connectionFailure = new MailConnectException(new SocketConnectException(
      providerMessage(),
      handshakeFailure,
      "smtp.private.example",
      465,
      5_000
    ));

    assertFailure(
      new MailSendException(providerMessage(), connectionFailure),
      MailDeliveryFailureClass.PERMANENT,
      "SMTP_TLS_CONFIGURATION_FAILED"
    );
  }

  @Test
  void conflictingConnectionAndAuthenticationSignalsAreIndeterminate() {
    assertFailure(
      new MailSendException(Map.of(
        "connection", connectionFailure(),
        "authentication", new AuthenticationFailedException(providerMessage())
      )),
      MailDeliveryFailureClass.INDETERMINATE,
      "SMTP_DELIVERY_INDETERMINATE"
    );
  }

  @Test
  void conflictingSmtpAndPostConnectionTimeoutSignalsAreIndeterminate() {
    SMTPSendFailedException smtpFailure = new SMTPSendFailedException(
      "DATA",
      550,
      providerMessage(),
      new SocketTimeoutException(providerMessage()),
      null,
      null,
      null
    );

    assertFailure(
      new MailSendException(providerMessage(), smtpFailure),
      MailDeliveryFailureClass.INDETERMINATE,
      "SMTP_DELIVERY_INDETERMINATE"
    );
  }

  @Test
  void timeoutOutsideTheConnectionPhaseIsIndeterminate() {
    assertFailure(
      new MailSendException(providerMessage(), new SocketTimeoutException(providerMessage())),
      MailDeliveryFailureClass.INDETERMINATE,
      "SMTP_DELIVERY_INDETERMINATE"
    );
  }

  @Test
  void unknownProviderFailureIsIndeterminate() {
    assertFailure(
      new MailSendException(providerMessage(), new IllegalStateException(providerMessage())),
      MailDeliveryFailureClass.INDETERMINATE,
      "SMTP_DELIVERY_INDETERMINATE"
    );
  }

  @Test
  void cyclicMessagingExceptionGraphTerminatesAsIndeterminate() {
    MessagingException first = new MessagingException(providerMessage());
    MessagingException second = new MessagingException(providerMessage());
    first.setNextException(second);
    second.setNextException(first);

    assertFailure(
      new MailSendException(providerMessage(), first),
      MailDeliveryFailureClass.INDETERMINATE,
      "SMTP_DELIVERY_INDETERMINATE"
    );
  }

  private AccountMailDeliveryCommand command(MailDeliveryPurpose purpose, String token) {
    return new AccountMailDeliveryCommand(
      "delivery-1", "account-1", purpose, "token-1", RECIPIENT, token,
      OBSERVED_AT.plusSeconds(1_800)
    );
  }

  private void assertFailure(
    RuntimeException providerFailure,
    MailDeliveryFailureClass expectedClass,
    String expectedCode
  ) {
    String rawToken = "secret-reset-token";
    doThrow(providerFailure).when(mailSender).send(Mockito.any(MimeMessage.class));

    MailDeliveryFailure failure = catchThrowableOfType(
      () -> delivery.deliver(command(MailDeliveryPurpose.PASSWORD_RESET, rawToken)),
      MailDeliveryFailure.class
    );

    assertThat(failure.failureClass()).isEqualTo(expectedClass);
    assertThat(failure.errorCode()).isEqualTo(expectedCode);
    assertThat(failure)
      .hasMessage("Account mail delivery failed")
      .hasNoCause()
      .hasMessageNotContainingAny(RECIPIENT, rawToken, "smtp-password", providerMessage());
    assertThat(health.snapshot()).isEqualTo(new MailCapabilityHealth.MailHealthSnapshot(
      MailCapabilityHealth.Status.DEGRADED,
      MailCapabilityHealth.Reason.DELIVERY_FAILED,
      OBSERVED_AT
    ));
    assertThat(health.snapshot().toString())
      .doesNotContain(RECIPIENT, rawToken, "smtp-password", providerMessage());
  }

  private String providerMessage() {
    return "provider rejected " + RECIPIENT + " token=secret-reset-token password=smtp-password";
  }

  private MailConnectException connectionFailure() {
    return new MailConnectException(new SocketConnectException(
      providerMessage(),
      new SocketTimeoutException(providerMessage()),
      "smtp.private.example",
      2525,
      5_000
    ));
  }

  private MimeMessage sentMessage() {
    ArgumentCaptor<MimeMessage> message = ArgumentCaptor.forClass(MimeMessage.class);
    verify(mailSender).send(message.capture());
    return message.getValue();
  }
}
