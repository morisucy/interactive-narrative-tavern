package com.intavern.testconsole;

import com.intavern.config.EmailVerificationProperties;
import com.intavern.config.TestConsoleProperties;
import java.util.Map;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 5)
public class TestConsoleStartupScenarioRunner implements ApplicationRunner {

  private final EmailVerificationProperties emailVerification;
  private final TestConsoleProperties testConsole;
  private final TestScenarioRegistry scenarios;

  public TestConsoleStartupScenarioRunner(
    EmailVerificationProperties emailVerification,
    TestConsoleProperties testConsole,
    TestScenarioRegistry scenarios
  ) {
    this.emailVerification = emailVerification;
    this.testConsole = testConsole;
    this.scenarios = scenarios;
  }

  @Override
  public void run(ApplicationArguments args) {
    if (emailVerification.bypassEnabled()) {
      scenarios.activate(
        TestScenarioCode.EMAIL_VERIFICATION_BYPASS,
        "global",
        testConsole.startupScenarioTtlSeconds(),
        Map.of()
      );
    }
  }
}
