package com.intavern.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Closes the application after Flyway and startup runners finish during the
 * database-only phase of an automated cutover. The property is never enabled
 * by the normal runtime, so a regular Java server remains long-lived.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
@ConditionalOnProperty(name = "intavern.cutover.migration-only", havingValue = "true")
public final class CutoverMigrationRunner implements ApplicationRunner {

  private final ConfigurableApplicationContext applicationContext;

  public CutoverMigrationRunner(ConfigurableApplicationContext applicationContext) {
    this.applicationContext = applicationContext;
  }

  @Override
  public void run(ApplicationArguments args) {
    SpringApplication.exit(applicationContext);
  }
}
