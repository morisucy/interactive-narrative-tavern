package com.intavern.testconsole;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.intavern.config.ControllableClock;
import com.intavern.generation.GenerationCancellation;
import com.intavern.generation.NarrativeModelClient.GenerationRequest;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.Test;

class ScenarioNarrativeModelClientTest {

  @Test
  void returnsNamedDeterministicSuccessMalformedAndEmptyResponses() {
    TestScenarioRegistry registry = registry();
    ScenarioNarrativeModelClient client = new ScenarioNarrativeModelClient(registry);

    registry.activate(TestScenarioCode.FAKE_LLM_SUCCESS, "attempt:opening", 60, Map.of());
    var success = client.generate(request("attempt:opening"), new GenerationCancellation())
      .toCompletableFuture().join();
    assertThat(success.rawOutput()).contains("The lantern flares");
    assertThat(success.providerModel()).isEqualTo("fake-deterministic-v1");

    registry.activate(TestScenarioCode.FAKE_LLM_MALFORMED, "attempt:opening", 60, Map.of());
    assertThat(client.generate(request("attempt:opening"), new GenerationCancellation())
      .toCompletableFuture().join().rawOutput()).isEqualTo("{not-json");

    registry.activate(TestScenarioCode.FAKE_LLM_EMPTY, "attempt:opening", 60, Map.of());
    assertThat(client.generate(request("attempt:opening"), new GenerationCancellation())
      .toCompletableFuture().join().rawOutput()).isEmpty();
  }

  @Test
  void returnsSchemaShapedManifestForCustomWorldGenerationScope() {
    TestScenarioRegistry registry = registry();
    ScenarioNarrativeModelClient client = new ScenarioNarrativeModelClient(registry);
    registry.activate(TestScenarioCode.FAKE_LLM_SUCCESS, "custom-world:account-1", 60, Map.of());

    var response = client.generate(request("custom-world:account-1"), new GenerationCancellation())
      .toCompletableFuture().join();

    assertThat(response.rawOutput()).contains("intavern.world.v1").contains("initialAttributes");
  }

  @Test
  void exposesFailureTimeoutAndCancellableSlowScenarios() {
    TestScenarioRegistry registry = registry();
    ScenarioNarrativeModelClient client = new ScenarioNarrativeModelClient(registry);

    registry.activate(TestScenarioCode.FAKE_LLM_FAILURE, "attempt:turn", 60, Map.of());
    assertThatThrownBy(() -> client.generate(request("attempt:turn"), new GenerationCancellation())
      .toCompletableFuture().join())
      .isInstanceOf(CompletionException.class)
      .hasCauseInstanceOf(ScenarioModelException.class);

    registry.activate(TestScenarioCode.FAKE_LLM_TIMEOUT, "attempt:turn", 60, Map.of());
    assertThatThrownBy(() -> client.generate(request("attempt:turn"), new GenerationCancellation())
      .toCompletableFuture().join())
      .isInstanceOf(CompletionException.class)
      .hasCauseInstanceOf(java.util.concurrent.TimeoutException.class);

    registry.activate(TestScenarioCode.FAKE_LLM_SLOW, "attempt:turn", 60, Map.of("delayMs", "5000"));
    GenerationCancellation cancellation = new GenerationCancellation();
    var slow = client.generate(request("attempt:turn"), cancellation).toCompletableFuture();
    assertThat(slow).isNotDone();
    cancellation.requestCancellation();
    assertThat(slow).isCancelled();
  }

  @Test
  void cancellationPendingScenarioCompletesOnlyWhenCancellationIsRequested() {
    TestScenarioRegistry registry = registry();
    ScenarioNarrativeModelClient client = new ScenarioNarrativeModelClient(registry);
    registry.activate(TestScenarioCode.GENERATION_CANCEL_PENDING, "attempt:cancel", 60, Map.of());
    GenerationCancellation cancellation = new GenerationCancellation();

    var pending = client.generate(request("attempt:cancel"), cancellation).toCompletableFuture();
    assertThat(pending).isNotDone();

    cancellation.requestCancellation();
    assertThat(pending).isCancelled();
  }

  private TestScenarioRegistry registry() {
    return new TestScenarioRegistry(3600, java.time.Instant::now, new ControllableClock(ZoneOffset.UTC));
  }

  private GenerationRequest request(String scope) {
    return new GenerationRequest("attempt-1", "model-profile-test", "prompt", scope);
  }
}
