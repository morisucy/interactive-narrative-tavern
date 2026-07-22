package com.intavern.auth;

import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.MessagingException;
import jakarta.mail.SendFailedException;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.MimeMessage;
import java.io.UnsupportedEncodingException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.Objects;
import java.util.Set;
import javax.net.ssl.SSLHandshakeException;
import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
import org.eclipse.angus.mail.smtp.SMTPSenderFailedException;
import org.eclipse.angus.mail.util.MailConnectException;
import org.eclipse.angus.mail.util.SocketConnectException;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

/** Delivers purpose-specific Account links through the configured SMTP sender. */
public class SmtpAccountMailDelivery implements AccountMailDelivery {

  private static final String CONNECTIVITY_ERROR_CODE = "SMTP_CONNECTIVITY_FAILURE";
  private static final String TRANSIENT_REJECTION_ERROR_CODE = "SMTP_TRANSIENT_REJECTION";
  private static final String AUTHENTICATION_ERROR_CODE = "SMTP_AUTHENTICATION_FAILED";
  private static final String RECIPIENT_REJECTION_ERROR_CODE = "SMTP_RECIPIENT_REJECTED";
  private static final String SENDER_REJECTION_ERROR_CODE = "SMTP_SENDER_REJECTED";
  private static final String PERMANENT_REJECTION_ERROR_CODE = "SMTP_PERMANENT_REJECTION";
  private static final String TLS_CONFIGURATION_ERROR_CODE = "SMTP_TLS_CONFIGURATION_FAILED";
  private static final String INDETERMINATE_ERROR_CODE = "SMTP_DELIVERY_INDETERMINATE";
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
      throw sanitizedFailure(exception);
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

  private MailDeliveryFailure sanitizedFailure(Throwable providerFailure) {
    FailureDecision decision = classify(providerFailure);
    return new MailDeliveryFailure(decision.failureClass(), decision.errorCode());
  }

  private FailureDecision classify(Throwable providerFailure) {
    EnumSet<FailureSignal> signals = EnumSet.noneOf(FailureSignal.class);
    ArrayDeque<Throwable> pending = new ArrayDeque<>();
    Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
    pending.add(Objects.requireNonNull(providerFailure, "providerFailure"));

    while (!pending.isEmpty()) {
      Throwable current = pending.removeFirst();
      if (!visited.add(current)) {
        continue;
      }
      int nestedBefore = pending.size();
      boolean recognized = collectSignals(current, signals);
      // The nested certificate/provider exception explains an already decisive TLS handshake
      // failure; treating that detail as an independent unknown signal loses the stable class.
      if (!(current instanceof SSLHandshakeException)) {
        addIfPresent(pending, current.getCause());
      }
      if (current instanceof MessagingException messagingException) {
        addIfPresent(pending, messagingException.getNextException());
      }
      if (current instanceof MailSendException mailSendException) {
        for (Exception messageException : mailSendException.getMessageExceptions()) {
          addIfPresent(pending, messageException);
        }
      }
      if (!recognized && pending.size() == nestedBefore) {
        signals.add(FailureSignal.UNKNOWN);
      }
    }

    boolean hasConnectionSignal = signals.contains(FailureSignal.CONNECTION_PHASE);
    boolean hasTransientRejection = signals.contains(FailureSignal.TRANSIENT_REJECTION);
    boolean hasAuthenticationFailure = signals.contains(FailureSignal.AUTHENTICATION);
    boolean hasRecipientRejection = signals.contains(FailureSignal.RECIPIENT_REJECTION);
    boolean hasSenderRejection = signals.contains(FailureSignal.SENDER_REJECTION);
    boolean hasPermanentRejection = signals.contains(FailureSignal.PERMANENT_REJECTION);
    boolean hasTlsFailure = signals.contains(FailureSignal.TLS_CONFIGURATION);
    boolean hasSocketUncertainty = signals.contains(FailureSignal.SOCKET_OR_TIMEOUT);
    boolean hasUnknownFailure = signals.contains(FailureSignal.UNKNOWN);
    int specificPermanentSignals = (hasAuthenticationFailure ? 1 : 0)
      + (hasRecipientRejection ? 1 : 0)
      + (hasSenderRejection ? 1 : 0)
      + (hasTlsFailure ? 1 : 0);

    if (hasConnectionSignal) {
      if (hasTransientRejection || hasAuthenticationFailure || hasRecipientRejection
        || hasSenderRejection || hasPermanentRejection || hasUnknownFailure) {
        return indeterminate();
      }
      if (hasTlsFailure) {
        return permanent(TLS_CONFIGURATION_ERROR_CODE);
      }
      return transientFailure(CONNECTIVITY_ERROR_CODE);
    }
    if (hasTransientRejection) {
      if (specificPermanentSignals > 0 || hasPermanentRejection
        || hasSocketUncertainty || hasUnknownFailure) {
        return indeterminate();
      }
      return transientFailure(TRANSIENT_REJECTION_ERROR_CODE);
    }
    if (specificPermanentSignals > 1 || hasSocketUncertainty || hasUnknownFailure) {
      return indeterminate();
    }
    if (hasAuthenticationFailure) {
      return permanent(AUTHENTICATION_ERROR_CODE);
    }
    if (hasRecipientRejection) {
      return permanent(RECIPIENT_REJECTION_ERROR_CODE);
    }
    if (hasSenderRejection) {
      return permanent(SENDER_REJECTION_ERROR_CODE);
    }
    if (hasTlsFailure) {
      return permanent(TLS_CONFIGURATION_ERROR_CODE);
    }
    if (hasPermanentRejection) {
      return permanent(PERMANENT_REJECTION_ERROR_CODE);
    }
    return indeterminate();
  }

  private boolean collectSignals(Throwable failure, EnumSet<FailureSignal> signals) {
    boolean recognized = false;
    if (failure instanceof MailConnectException
      || failure instanceof SocketConnectException
      || failure instanceof ConnectException
      || failure instanceof NoRouteToHostException
      || failure instanceof UnknownHostException) {
      signals.add(FailureSignal.CONNECTION_PHASE);
      recognized = true;
    }
    if (failure instanceof SMTPSendFailedException smtpFailure) {
      collectSmtpStatus(smtpFailure.getReturnCode(), signals);
      recognized = true;
    } else if (failure instanceof SMTPAddressFailedException smtpFailure) {
      collectAddressStatus(smtpFailure.getReturnCode(), signals);
      recognized = true;
    } else if (failure instanceof SMTPSenderFailedException smtpFailure) {
      collectSenderStatus(smtpFailure.getReturnCode(), signals);
      recognized = true;
    }
    if (failure instanceof MailAuthenticationException
      || failure instanceof AuthenticationFailedException) {
      signals.add(FailureSignal.AUTHENTICATION);
      recognized = true;
    }
    if (failure instanceof AddressException
      || failure instanceof SendFailedException sendFailure
        && sendFailure.getInvalidAddresses() != null
        && sendFailure.getInvalidAddresses().length > 0) {
      signals.add(FailureSignal.RECIPIENT_REJECTION);
      recognized = true;
    }
    if (failure instanceof SocketTimeoutException || failure instanceof SocketException) {
      signals.add(FailureSignal.SOCKET_OR_TIMEOUT);
      recognized = true;
    }
    if (failure instanceof SSLHandshakeException) {
      signals.add(FailureSignal.TLS_CONFIGURATION);
      recognized = true;
    }
    return recognized;
  }

  private void collectSmtpStatus(int returnCode, EnumSet<FailureSignal> signals) {
    if (returnCode >= 400 && returnCode < 500) {
      signals.add(FailureSignal.TRANSIENT_REJECTION);
    } else if (returnCode >= 500 && returnCode < 600) {
      signals.add(FailureSignal.PERMANENT_REJECTION);
    } else {
      signals.add(FailureSignal.UNKNOWN);
    }
  }

  private void collectAddressStatus(int returnCode, EnumSet<FailureSignal> signals) {
    if (returnCode >= 400 && returnCode < 500) {
      signals.add(FailureSignal.TRANSIENT_REJECTION);
    } else if (returnCode >= 500 && returnCode < 600) {
      signals.add(FailureSignal.RECIPIENT_REJECTION);
    } else {
      signals.add(FailureSignal.UNKNOWN);
    }
  }

  private void collectSenderStatus(int returnCode, EnumSet<FailureSignal> signals) {
    if (returnCode >= 400 && returnCode < 500) {
      signals.add(FailureSignal.TRANSIENT_REJECTION);
    } else if (returnCode >= 500 && returnCode < 600) {
      signals.add(FailureSignal.SENDER_REJECTION);
    } else {
      signals.add(FailureSignal.UNKNOWN);
    }
  }

  private FailureDecision transientFailure(String errorCode) {
    return new FailureDecision(MailDeliveryFailureClass.TRANSIENT, errorCode);
  }

  private FailureDecision permanent(String errorCode) {
    return new FailureDecision(MailDeliveryFailureClass.PERMANENT, errorCode);
  }

  private FailureDecision indeterminate() {
    return new FailureDecision(
      MailDeliveryFailureClass.INDETERMINATE,
      INDETERMINATE_ERROR_CODE
    );
  }

  private void addIfPresent(ArrayDeque<Throwable> pending, Throwable failure) {
    if (failure != null) {
      pending.addLast(failure);
    }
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

  private record FailureDecision(
    MailDeliveryFailureClass failureClass,
    String errorCode
  ) {
  }

  private enum FailureSignal {
    CONNECTION_PHASE,
    TRANSIENT_REJECTION,
    AUTHENTICATION,
    RECIPIENT_REJECTION,
    SENDER_REJECTION,
    PERMANENT_REJECTION,
    TLS_CONFIGURATION,
    SOCKET_OR_TIMEOUT,
    UNKNOWN
  }
}
