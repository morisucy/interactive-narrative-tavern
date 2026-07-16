package com.intavern.account;

import com.intavern.config.AdminBootstrapProperties;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class FirstAdminBootstrapRunner implements ApplicationRunner {

  private final AdminBootstrapProperties properties;
  private final AccountProvisioningService provisioningService;

  public FirstAdminBootstrapRunner(
    AdminBootstrapProperties properties,
    AccountProvisioningService provisioningService
  ) {
    this.properties = properties;
    this.provisioningService = provisioningService;
  }

  @Override
  public void run(ApplicationArguments args) {
    if (!properties.enabled()) {
      return;
    }
    if (!StringUtils.hasText(properties.email()) || !StringUtils.hasText(properties.password())) {
      throw new IllegalStateException("First-admin bootstrap requires email and password deployment secrets");
    }
    provisioningService.bootstrapFirstAdministrator(properties.email(), properties.nickname(), properties.password());
  }
}
