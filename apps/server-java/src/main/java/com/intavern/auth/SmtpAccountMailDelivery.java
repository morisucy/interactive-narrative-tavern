package com.intavern.auth;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Objects;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

/** Delivers purpose-specific Account links through the configured SMTP sender. */
public class SmtpAccountMailDelivery implements AccountMailDelivery {

  private static final String DELIVERY_FAILED_MESSAGE = "Account mail delivery failed";
  private static final MailTemplate EMAIL_VERIFICATION_TEMPLATE = new MailTemplate(
    "/verify-email#token=",
    "Verify your Interactive Narrative Tavern account",
    "Verify your email address"
  );
  private static final MailTemplate PASSWORD_RESET_TEMPLATE = new MailTemplate(
    "/reset-password#token=",
    "Reset your Interactive Narrative Tavern password",
    "Reset your password"
  );

  private final JavaMailSender mailSender;
  private final String frontendUrl;
  private final String fromAddress;
  private final String fromName;
  private final MailCapabilityHealth health;
  private final Clock clock;

  public SmtpAccountMailDelivery(
    JavaMailSender mailSender,
    String frontendUrl,
    String fromAddress,
    String fromName,
    MailCapabilityHealth health,
    Clock clock
  ) {
    this.mailSender = Objects.requireNonNull(mailSender, "mailSender");
    this.frontendUrl = withoutTrailingSlash(Objects.requireNonNull(frontendUrl, "frontendUrl"));
    this.fromAddress = Objects.requireNonNull(fromAddress, "fromAddress");
    this.fromName = fromName;
    this.health = Objects.requireNonNull(health, "health");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public void deliver(AccountMailDeliveryCommand command) {
    try {
      mailSender.send(messageFor(command));
    } catch (MessagingException | UnsupportedEncodingException | RuntimeException exception) {
      health.recordDeliveryFailed(clock.instant());
      // Provider exceptions may embed the MimeMessage, recipient, body or transport details.
      throw new MailSendException(DELIVERY_FAILED_MESSAGE);
    }
    health.recordDeliverySucceeded(clock.instant());
  }

  private MimeMessage messageFor(AccountMailDeliveryCommand command)
    throws MessagingException, UnsupportedEncodingException {
    Objects.requireNonNull(command, "command");
    MailTemplate template = templateFor(command.purpose());
    String actionUrl = actionUrl(template.path(), command.rawToken());
    MimeMessage message = mailSender.createMimeMessage();
    MimeMessageHelper helper = new MimeMessageHelper(message, StandardCharsets.UTF_8.name());
    if (fromName == null || fromName.isBlank()) {
      helper.setFrom(fromAddress);
    } else {
      helper.setFrom(fromAddress, fromName.trim());
    }
    helper.setTo(command.recipient());
    helper.setSubject(template.subject());
    helper.setText(body(template.instruction(), actionUrl, command.expiresAt().toString()));
    return message;
  }

  private String actionUrl(String path, String rawToken) {
    return frontendUrl + path + URLEncoder.encode(
      Objects.requireNonNull(rawToken, "rawToken"), StandardCharsets.UTF_8
    );
  }

  private String body(String instruction, String actionUrl, String expiresAt) {
    return instruction + ":\n" + actionUrl + "\n\nThis link expires at " + expiresAt + ".";
  }

  private MailTemplate templateFor(MailDeliveryPurpose purpose) {
    return switch (Objects.requireNonNull(purpose, "purpose")) {
      case EMAIL_VERIFICATION -> EMAIL_VERIFICATION_TEMPLATE;
      case PASSWORD_RESET -> PASSWORD_RESET_TEMPLATE;
    };
  }

  private static String withoutTrailingSlash(String value) {
    int end = value.length();
    while (end > 0 && value.charAt(end - 1) == '/') {
      end--;
    }
    return value.substring(0, end);
  }

  private record MailTemplate(String path, String subject, String instruction) {
  }
}
