package com.intavern.account;

import com.intavern.config.LocalFixtureProperties;
import java.util.Arrays;
import java.util.List;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class LocalAccountFixtureRunner implements ApplicationRunner {

  private final LocalFixtureProperties properties;
  private final AccountProvisioningService provisioningService;
  private final Environment environment;

  public LocalAccountFixtureRunner(
    LocalFixtureProperties properties,
    AccountProvisioningService provisioningService,
    Environment environment
  ) {
    this.properties = properties;
    this.provisioningService = provisioningService;
    this.environment = environment;
  }

  @Override
  public void run(ApplicationArguments args) {
    if (!properties.enabled()) {
      return;
    }
    if (Arrays.stream(environment.getActiveProfiles()).noneMatch(profile -> profile.equals("local") || profile.equals("test"))) {
      throw new IllegalStateException("Local Account fixtures require the local or test profile");
    }
    provisioningService.provisionActiveAccount(
      "user-admin",
      "admin@example.com",
      "admin",
      properties.adminPassword(),
      "ADMIN",
      "ADMIN_FULL",
      AccountProvisioningService.allFeatures()
    );
    provisioningService.provisionActiveAccount(
      "user-tester",
      "tester@example.com",
      "tester",
      properties.testerPassword(),
      "TESTER",
      "TESTER_FULL",
      AccountProvisioningService.allFeatures()
    );
    provisioningService.provisionActiveAccount(
      "user-normal",
      "user@example.com",
      "user",
      properties.playerPassword(),
      "USER",
      "FREE",
      List.of("gameplay.core")
    );
  }
}
