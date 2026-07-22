package com.intavern.config;

import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "intavern.mail")
public record MailProperties(
  boolean enabled,
  String fromAddress,
  String fromName,
  Smtp smtp
) {

  private static final long MAX_SMTP_TIMEOUT_MS = Integer.MAX_VALUE;

  public record Smtp(
    String host,
    int port,
    String username,
    String password,
    boolean auth,
    boolean starttls,
    long connectionTimeoutMs,
    long readTimeoutMs,
    long writeTimeoutMs
  ) {
  }

  public void validateForStartup() {
    if (!enabled) {
      return;
    }
    if (!isValidBareEmailAddress(fromAddress)
      || containsLineBreak(fromName)
      || smtp == null
      || !isValidSmtpHost(smtp.host())
      || smtp.port() <= 0
      || smtp.port() > 65_535
      || !isValidTimeout(smtp.connectionTimeoutMs())
      || !isValidTimeout(smtp.readTimeoutMs())
      || !isValidTimeout(smtp.writeTimeoutMs())) {
      throw new IllegalStateException(
        "Enabled mail delivery requires a valid sender and SMTP transport"
      );
    }
    if (smtp.auth() && (isBlank(smtp.username()) || isBlank(smtp.password()))) {
      throw new IllegalStateException("Authenticated SMTP requires username and password");
    }
  }

  private static boolean isBlank(String value) {
    return value == null || value.isBlank();
  }

  private static boolean isValidTimeout(long value) {
    return value > 0 && value <= MAX_SMTP_TIMEOUT_MS;
  }

  private static boolean containsLineBreak(String value) {
    return value != null && (value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0);
  }

  private static boolean isValidBareEmailAddress(String value) {
    if (isBlank(value) || containsLineBreak(value) || !value.equals(value.trim())) {
      return false;
    }
    try {
      InternetAddress address = new InternetAddress(value, true);
      address.validate();
      return address.getPersonal() == null && value.equals(address.getAddress());
    } catch (AddressException exception) {
      return false;
    }
  }

  private static boolean isValidSmtpHost(String value) {
    return !isBlank(value)
      && value.equals(value.trim())
      && value.chars().noneMatch(Character::isWhitespace)
      && value.chars().noneMatch(Character::isISOControl);
  }
}
