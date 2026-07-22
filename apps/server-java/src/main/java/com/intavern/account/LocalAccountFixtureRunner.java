package com.intavern.account;

import com.intavern.config.LocalFixtureProperties;
import com.intavern.testconsole.TestFixtureService;
import java.util.Arrays;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 30)
public class LocalAccountFixtureRunner implements ApplicationRunner {

  private final LocalFixtureProperties properties;
  private final TestFixtureService fixtureService;
  private final Environment environment;

  public LocalAccountFixtureRunner(
    LocalFixtureProperties properties,
    TestFixtureService fixtureService,
    Environment environment
  ) {
    this.properties = properties;
    this.fixtureService = fixtureService;
    this.environment = environment;
  }

  @Override
  public void run(ApplicationArguments args) {
    if (!properties.enabled()) {
      return;
    }
    boolean localProfile = Arrays.stream(environment.getActiveProfiles()).anyMatch("local"::equals);
    boolean testProfile = Arrays.stream(environment.getActiveProfiles()).anyMatch("test"::equals);
    if (!localProfile && !testProfile) {
      throw new IllegalStateException("Local Account fixtures require the local or test profile");
    }
    if (localProfile) {
      fixtureService.applyM1Active();
      return;
    }
    fixtureService.applyM1Clean();
  }
}
