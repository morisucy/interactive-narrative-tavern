package com.intavern.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class MailPropertiesTest {

  @Test
  void disabledMailAllowsAnEmptyProviderConfiguration() {
    MailProperties properties = properties(false, "", "", false, "", "", 0, 0, 0, 0);

    assertThatCode(properties::validateForStartup).doesNotThrowAnyException();
  }

  @Test
  void enabledMailRequiresSenderHostPortAndTimeouts() {
    MailProperties properties = properties(true, "", "", false, "", "", 0, 0, 0, 0);

    assertThatThrownBy(properties::validateForStartup)
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Enabled mail delivery requires a valid sender and SMTP transport");
  }

  @Test
  void authenticatedSmtpRequiresBothCredentialsWithoutEchoingTheirValues() {
    String username = "private-smtp-username";
    String password = "private-smtp-password";
    MailProperties[] invalidConfigurations = {
      properties(
        true, "smtp.example.com", "no-reply@example.com", true, "", password,
        2_000, 3_000, 4_000, 587
      ),
      properties(
        true, "smtp.example.com", "no-reply@example.com", true, username, "",
        2_000, 3_000, 4_000, 587
      )
    };

    for (MailProperties properties : invalidConfigurations) {
      assertThatThrownBy(properties::validateForStartup)
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("Authenticated SMTP requires username and password")
        .hasMessageNotContaining(username)
        .hasMessageNotContaining(password);
    }
  }

  @Test
  void enabledMailRequiresABareValidSenderAddress() {
    String[] invalidAddresses = {
      "not-an-email",
      "Interactive Tavern <no-reply@example.com>",
      " no-reply@example.com",
      "no-reply@example.com\r\nBcc: attacker@example.com"
    };

    for (String address : invalidAddresses) {
      MailProperties properties = properties(
        true, "smtp.example.com", address, false, "", "",
        2_000, 3_000, 4_000, 587
      );

      assertThatThrownBy(properties::validateForStartup)
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("Enabled mail delivery requires a valid sender and SMTP transport")
        .hasMessageNotContaining(address);
    }
  }

  @Test
  void enabledMailRejectsPortsOutsideTheTcpRange() {
    for (int port : new int[] {0, 65_536}) {
      MailProperties properties = properties(
        true, "smtp.example.com", "no-reply@example.com", false, "", "",
        2_000, 3_000, 4_000, port
      );

      assertThatThrownBy(properties::validateForStartup)
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("Enabled mail delivery requires a valid sender and SMTP transport");
    }
  }

  @Test
  void enabledMailRejectsHostsContainingWhitespace() {
    for (String host : new String[] {" smtp.example.com", "smtp .example.com", "smtp.example.com\n"}) {
      MailProperties properties = properties(
        true, host, "no-reply@example.com", false, "", "",
        2_000, 3_000, 4_000, 587
      );

      assertThatThrownBy(properties::validateForStartup)
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("Enabled mail delivery requires a valid sender and SMTP transport")
        .hasMessageNotContaining(host);
    }
  }

  @Test
  void enabledMailAcceptsTcpPortRangeBoundaries() {
    for (int port : new int[] {1, 65_535}) {
      MailProperties properties = properties(
        true, "smtp.example.com", "no-reply@example.com", false, "", "",
        2_000, 3_000, 4_000, port
      );

      assertThatCode(properties::validateForStartup).doesNotThrowAnyException();
    }
  }

  @Test
  void enabledMailRequiresEveryTransportTimeoutToBePositive() {
    long[][] invalidTimeouts = {
      {0, 3_000, 4_000},
      {2_000, 0, 4_000},
      {2_000, 3_000, 0},
      {(long) Integer.MAX_VALUE + 1, 3_000, 4_000},
      {2_000, (long) Integer.MAX_VALUE + 1, 4_000},
      {2_000, 3_000, (long) Integer.MAX_VALUE + 1}
    };

    for (long[] timeouts : invalidTimeouts) {
      MailProperties properties = properties(
        true, "smtp.example.com", "no-reply@example.com", false, "", "",
        timeouts[0], timeouts[1], timeouts[2], 587
      );

      assertThatThrownBy(properties::validateForStartup)
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("Enabled mail delivery requires a valid sender and SMTP transport");
    }
  }

  @Test
  void aCompleteEnabledConfigurationIsAccepted() {
    MailProperties properties = properties(
      true, "smtp.example.com", "no-reply@example.com", true, "smtp-user", "smtp-password",
      2_000, 3_000, 4_000, 587
    );

    assertThatCode(properties::validateForStartup).doesNotThrowAnyException();
  }

  private MailProperties properties(
    boolean enabled,
    String host,
    String fromAddress,
    boolean auth,
    String username,
    String password,
    long connectionTimeoutMs,
    long readTimeoutMs,
    long writeTimeoutMs,
    int port
  ) {
    return new MailProperties(
      enabled,
      fromAddress,
      "Interactive Tavern",
      new MailProperties.Smtp(
        host,
        port,
        username,
        password,
        auth,
        true,
        connectionTimeoutMs,
        readTimeoutMs,
        writeTimeoutMs
      )
    );
  }
}
