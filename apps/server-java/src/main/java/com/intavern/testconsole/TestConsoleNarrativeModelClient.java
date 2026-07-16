package com.intavern.testconsole;

import com.intavern.generation.GenerationCancellation;
import com.intavern.generation.NarrativeModelClient;
import java.util.concurrent.CompletionStage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Primary
@Component
@Profile({"local", "test"})
@ConditionalOnProperty(name = "intavern.test-console.enabled", havingValue = "true")
public class TestConsoleNarrativeModelClient implements NarrativeModelClient {

  private final ScenarioNarrativeModelClient scenarios;
  private final EphemeralNarrativeModelClient ephemeral;

  public TestConsoleNarrativeModelClient(
    ScenarioNarrativeModelClient scenarios,
    EphemeralNarrativeModelClient ephemeral
  ) {
    this.scenarios = scenarios;
    this.ephemeral = ephemeral;
  }

  @Override
  public CompletionStage<GenerationResponse> generate(
    GenerationRequest request,
    GenerationCancellation cancellation
  ) {
    return request.modelProfileRevisionId().startsWith("test-ephemeral-")
      ? ephemeral.generate(request, cancellation)
      : scenarios.generate(request, cancellation);
  }
}
