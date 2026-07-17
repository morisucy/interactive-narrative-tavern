package com.intavern.testconsole;

import com.intavern.generation.GenerationExecutionFaults;
import com.intavern.generation.SimulatedGenerationCrashException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile({"local", "test"})
@ConditionalOnProperty(name = "intavern.test-console.enabled", havingValue = "true")
public class TestConsoleGenerationExecutionFaults implements GenerationExecutionFaults {

  private final TestScenarioRegistry registry;

  public TestConsoleGenerationExecutionFaults(TestScenarioRegistry registry) {
    this.registry = registry;
  }

  @Override
  public void beforeProviderCall(String attemptId, String scenarioScope) {
    if (registry.consume(TestScenarioCode.GENERATION_HANDLER_FAILURE, scenarioScope)) {
      throw new IllegalStateException("Injected Generation handler failure");
    }
    if (registry.consume(TestScenarioCode.GENERATION_CRASH_BEFORE_CALL, scenarioScope)
      || registry.consume(TestScenarioCode.GENERATION_DUPLICATE_REDELIVERY, scenarioScope)) {
      throw new SimulatedGenerationCrashException("before-provider-call");
    }
  }

  @Override
  public void afterProviderResponse(String attemptId, String scenarioScope) {
    if (registry.consume(TestScenarioCode.GENERATION_CRASH_AFTER_RESPONSE, scenarioScope)) {
      throw new SimulatedGenerationCrashException("after-provider-response");
    }
  }

  @Override
  public void afterProviderStart(String attemptId, String scenarioScope) {
    if (registry.consume(TestScenarioCode.GENERATION_CRASH_AFTER_PROVIDER_START, scenarioScope)) {
      throw new SimulatedGenerationCrashException("after-provider-start");
    }
  }
}
