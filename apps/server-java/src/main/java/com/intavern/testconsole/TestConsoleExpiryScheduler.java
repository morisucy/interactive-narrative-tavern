package com.intavern.testconsole;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile({"local", "test"})
@ConditionalOnProperty(name = "intavern.test-console.enabled", havingValue = "true")
public class TestConsoleExpiryScheduler {

  private final TestScenarioRegistry scenarios;
  private final EphemeralProviderRegistry ephemeralProvider;

  public TestConsoleExpiryScheduler(
    TestScenarioRegistry scenarios,
    EphemeralProviderRegistry ephemeralProvider
  ) {
    this.scenarios = scenarios;
    this.ephemeralProvider = ephemeralProvider;
  }

  @Scheduled(fixedDelayString = "${intavern.test-console.cleanup-interval-ms:1000}")
  public void clearExpiredControls() {
    scenarios.active();
    ephemeralProvider.snapshots();
  }
}
