package com.intavern;

import com.intavern.config.AppProperties;
import com.intavern.config.AdminBootstrapProperties;
import com.intavern.config.AccountMailJobProperties;
import com.intavern.config.LocalFixtureProperties;
import com.intavern.config.MailProperties;
import com.intavern.config.MailJobRunnerProperties;
import com.intavern.config.EmailVerificationProperties;
import com.intavern.config.PasswordResetProperties;
import com.intavern.config.ReferenceDataProperties;
import com.intavern.config.GenerationRecoveryProperties;
import com.intavern.config.GenerationGovernanceProperties;
import com.intavern.config.RuntimeRoleProperties;
import com.intavern.config.TestConsoleProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@EnableConfigurationProperties({
  AppProperties.class,
  AccountMailJobProperties.class,
  LocalFixtureProperties.class,
  AdminBootstrapProperties.class,
  EmailVerificationProperties.class,
  MailProperties.class,
  MailJobRunnerProperties.class,
  PasswordResetProperties.class,
  ReferenceDataProperties.class,
  GenerationGovernanceProperties.class,
  GenerationRecoveryProperties.class,
  RuntimeRoleProperties.class,
  TestConsoleProperties.class
})
public class TavernServerApplication {

  public static void main(String[] args) {
    SpringApplication.run(TavernServerApplication.class, args);
  }
}
