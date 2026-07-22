package com.intavern.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.intavern.auth.AccountMailDelivery;
import com.intavern.auth.SmtpAccountMailDelivery;
import com.intavern.auth.UnavailableAccountMailDelivery;
import com.intavern.testconsole.ScenarioAccountMailDelivery;
import com.intavern.testconsole.TestConsoleAvailability;
import com.intavern.testconsole.TestScenarioRegistry;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

class MailDeliveryConfigTest {

  @Test
  void smtpTransportMapsAuthenticationTlsAndEveryTimeout() {
    MailProperties properties = new MailProperties(
      true,
      "no-reply@example.com",
      "Interactive Tavern",
      new MailProperties.Smtp(
        "smtp.example.com",
        587,
        "smtp-user",
        "smtp-password",
        true,
        true,
        2_000,
        3_000,
        4_000
      )
    );

    JavaMailSenderImpl sender = (JavaMailSenderImpl) new MailDeliveryConfig()
      .intavernJavaMailSender(properties);

    assertThat(sender.getHost()).isEqualTo("smtp.example.com");
    assertThat(sender.getPort()).isEqualTo(587);
    assertThat(sender.getUsername()).isEqualTo("smtp-user");
    assertThat(sender.getPassword()).isEqualTo("smtp-password");
    assertThat(sender.getJavaMailProperties())
      .containsEntry("mail.smtp.auth", "true")
      .containsEntry("mail.smtp.starttls.enable", "true")
      .containsEntry("mail.smtp.starttls.required", "true")
      .containsEntry("mail.smtp.ssl.checkserveridentity", "true")
      .containsEntry("mail.smtp.connectiontimeout", "2000")
      .containsEntry("mail.smtp.timeout", "3000")
      .containsEntry("mail.smtp.writetimeout", "4000");
  }

  @Test
  void enabledMailRegistersOnlyTheSmtpDeliveryAdapter() {
    contextRunner(true).run(context -> {
      assertThat(context).hasSingleBean(AccountMailDelivery.class);
      assertThat(context.getBean(AccountMailDelivery.class))
        .isInstanceOf(SmtpAccountMailDelivery.class);
      assertThat(context).hasSingleBean(JavaMailSender.class);
    });
  }

  @Test
  void disabledMailRegistersOnlyTheUnavailableDeliveryAdapter() {
    contextRunner(false).run(context -> {
      assertThat(context).hasSingleBean(AccountMailDelivery.class);
      assertThat(context.getBean(AccountMailDelivery.class))
        .isInstanceOf(UnavailableAccountMailDelivery.class);
      assertThat(context).doesNotHaveBean(JavaMailSender.class);
    });
  }

  @Test
  void availableTestConsoleWrapsTheConfiguredAdapter() {
    TestConsoleAvailability availability = mock(TestConsoleAvailability.class);
    when(availability.available()).thenReturn(true);

    contextRunner(false)
      .withBean(TestScenarioRegistry.class, () -> mock(TestScenarioRegistry.class))
      .withBean(TestConsoleAvailability.class, () -> availability)
      .run(context -> assertThat(context.getBean(AccountMailDelivery.class))
        .isInstanceOf(ScenarioAccountMailDelivery.class));
  }

  private ApplicationContextRunner contextRunner(boolean enabled) {
    return new ApplicationContextRunner()
      .withUserConfiguration(MailDeliveryConfig.class)
      .withPropertyValues("intavern.mail.enabled=" + enabled)
      .withBean(Clock.class, Clock::systemUTC)
      .withBean(AppProperties.class, MailDeliveryConfigTest::appProperties)
      .withBean(MailProperties.class, () -> mailProperties(enabled));
  }

  private static AppProperties appProperties() {
    return new AppProperties(
      "http://localhost:5173",
      "http://localhost:5174",
      new AppProperties.MinioProperties(
        "http://localhost:9000",
        "access-key",
        "secret-key",
        "bucket"
      ),
      new AppProperties.AuthProperties(900, 604_800, 5, 900, 900, 5, 100, 900),
      new AppProperties.CookieProperties(false),
      new AppProperties.DevUserProperties("player@example.com", "Player"),
      new AppProperties.LlmProperties(
        "http://localhost:11434",
        "test-key",
        "test-model",
        1,
        5_000,
        "http://localhost:11434"
      )
    );
  }

  private static MailProperties mailProperties(boolean enabled) {
    return new MailProperties(
      enabled,
      enabled ? "no-reply@example.com" : "",
      "Interactive Tavern",
      new MailProperties.Smtp(
        enabled ? "smtp.example.com" : "",
        587,
        "smtp-user",
        "smtp-password",
        true,
        true,
        2_000,
        3_000,
        4_000
      )
    );
  }
}
