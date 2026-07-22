package com.intavern.config;

import com.intavern.auth.AccountMailDelivery;
import com.intavern.auth.MailCapabilityHealth;
import com.intavern.auth.SmtpAccountMailDelivery;
import com.intavern.auth.UnavailableAccountMailDelivery;
import com.intavern.testconsole.ScenarioAccountMailDelivery;
import com.intavern.testconsole.TestConsoleAvailability;
import com.intavern.testconsole.TestScenarioRegistry;
import java.time.Clock;
import java.util.Properties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

@Configuration(proxyBeanMethods = false)
public class MailDeliveryConfig {

  @Bean
  @ConditionalOnMissingBean(MailCapabilityHealth.class)
  MailCapabilityHealth mailCapabilityHealth(MailProperties properties, Clock clock) {
    properties.validateForStartup();
    return properties.enabled()
      ? MailCapabilityHealth.enabled(clock.instant())
      : MailCapabilityHealth.disabled(clock.instant());
  }

  @Bean("intavernJavaMailSender")
  @ConditionalOnProperty(name = "intavern.mail.enabled", havingValue = "true")
  JavaMailSender intavernJavaMailSender(MailProperties properties) {
    properties.validateForStartup();
    MailProperties.Smtp smtp = properties.smtp();
    JavaMailSenderImpl sender = new JavaMailSenderImpl();
    sender.setHost(smtp.host());
    sender.setPort(smtp.port());
    if (smtp.auth()) {
      sender.setUsername(smtp.username());
      sender.setPassword(smtp.password());
    }
    Properties javaMail = sender.getJavaMailProperties();
    javaMail.setProperty("mail.smtp.auth", Boolean.toString(smtp.auth()));
    javaMail.setProperty("mail.smtp.starttls.enable", Boolean.toString(smtp.starttls()));
    javaMail.setProperty("mail.smtp.starttls.required", Boolean.toString(smtp.starttls()));
    javaMail.setProperty("mail.smtp.ssl.checkserveridentity", Boolean.toString(smtp.starttls()));
    javaMail.setProperty("mail.smtp.connectiontimeout", Long.toString(smtp.connectionTimeoutMs()));
    javaMail.setProperty("mail.smtp.timeout", Long.toString(smtp.readTimeoutMs()));
    javaMail.setProperty("mail.smtp.writetimeout", Long.toString(smtp.writeTimeoutMs()));
    return sender;
  }

  @Bean
  @ConditionalOnProperty(name = "intavern.mail.enabled", havingValue = "true")
  @ConditionalOnMissingBean(AccountMailDelivery.class)
  AccountMailDelivery smtpAccountMailDelivery(
    @Qualifier("intavernJavaMailSender") JavaMailSender mailSender,
    MailProperties properties,
    AppProperties appProperties,
    MailCapabilityHealth health,
    Clock clock,
    ObjectProvider<TestScenarioRegistry> scenarios,
    ObjectProvider<TestConsoleAvailability> testConsoleAvailability
  ) {
    AccountMailDelivery delegate = new SmtpAccountMailDelivery(
      mailSender,
      appProperties.frontendUrl(),
      properties.fromAddress(),
      properties.fromName(),
      health,
      clock
    );
    return withTestScenarios(delegate, scenarios, testConsoleAvailability, health, clock);
  }

  @Bean
  @ConditionalOnProperty(
    name = "intavern.mail.enabled",
    havingValue = "false",
    matchIfMissing = true
  )
  @ConditionalOnMissingBean(AccountMailDelivery.class)
  AccountMailDelivery unavailableAccountMailDelivery(
    MailCapabilityHealth health,
    Clock clock,
    ObjectProvider<TestScenarioRegistry> scenarios,
    ObjectProvider<TestConsoleAvailability> testConsoleAvailability
  ) {
    AccountMailDelivery delegate = new UnavailableAccountMailDelivery(health, clock);
    return withTestScenarios(delegate, scenarios, testConsoleAvailability, health, clock);
  }

  private AccountMailDelivery withTestScenarios(
    AccountMailDelivery delegate,
    ObjectProvider<TestScenarioRegistry> scenarios,
    ObjectProvider<TestConsoleAvailability> testConsoleAvailability,
    MailCapabilityHealth health,
    Clock clock
  ) {
    TestScenarioRegistry registry = scenarios.getIfAvailable();
    TestConsoleAvailability availability = testConsoleAvailability.getIfAvailable();
    if (registry == null || availability == null || !availability.available()) {
      return delegate;
    }
    return new ScenarioAccountMailDelivery(delegate, registry, availability, health, clock);
  }
}
