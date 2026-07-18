package com.intavern.testconsole;

import com.intavern.generation.GenerationCancellation;
import com.intavern.generation.NarrativeModelClient;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile({"local", "test"})
@ConditionalOnProperty(name = "intavern.test-console.enabled", havingValue = "true")
public class ScenarioNarrativeModelClient implements NarrativeModelClient {

  private static final GenerationResponse SUCCESS = new GenerationResponse(
    "{\"narrative\":\"The lantern flares as the sealed letter opens.\",\"choices\":[\"Read the letter\",\"Question the courier\"]}",
    "fake-deterministic-v1",
    12,
    18
  );

  private static final GenerationResponse CUSTOM_WORLD_SUCCESS = new GenerationResponse(
    """
    {"worldCode":"MODEL_WORLD","worldName":"模型世界","revisionNo":1,"schemaVersion":"intavern.world.v1",
     "title":"模型世界","theme":"可验证的自定义世界","premise":"一座等待玩家探索的边境世界。",
     "opening":{"location":"边境驿站","situation":"一封无名信件带来新的选择。"},
     "rules":{"ruleSet":"intavern.adventure.v1","initialAttributes":{"resolve":3,"insight":3,"vitality":3},
     "attributeMinimum":0,"attributeMaximum":10,"maximumChangeMagnitude":2,"maxTurns":12,
     "choices":{"minimumCount":1,"maximumCount":6,"maximumTextLength":300},
     "actionEffects":{"OPENING":{},"OPTION":{"resolve":1},"FREE_TEXT":{"insight":1}},
     "events":[],"endings":[{"type":"WANDERER","priority":1,"atMaxTurns":true}]}}
    """,
    "fake-deterministic-v1",
    18,
    42
  );

  private final TestScenarioRegistry registry;

  public ScenarioNarrativeModelClient(TestScenarioRegistry registry) {
    this.registry = registry;
  }

  @Override
  public CompletionStage<GenerationResponse> generate(
    GenerationRequest request,
    GenerationCancellation cancellation
  ) {
    if (registry.consume(TestScenarioCode.GENERATION_CANCEL_PENDING, request.scenarioScope())) {
      CompletableFuture<GenerationResponse> pending = new CompletableFuture<>();
      cancellation.onCancellation(() -> pending.cancel(false));
      return pending;
    }
    TestScenarioActivation disconnect = registry.consumeActivation(
      TestScenarioCode.GENERATION_DISCONNECT, request.scenarioScope()
    );
    if (disconnect != null) {
      return slowResponse(disconnect, cancellation);
    }
    TestScenarioActivation cancellationRace = registry.consumeActivation(
      TestScenarioCode.GENERATION_CANCEL_COMMIT_RACE, request.scenarioScope()
    );
    if (cancellationRace != null) {
      return slowResponse(cancellationRace, cancellation);
    }
    TestScenarioActivation scenario = registry.activeFakeModelScenario(request.scenarioScope());
    if (scenario == null) {
      return CompletableFuture.failedFuture(new ScenarioModelException("No Fake LLM scenario is active"));
    }
    return switch (scenario.code()) {
      case FAKE_LLM_SUCCESS -> CompletableFuture.completedFuture(
        request.scenarioScope().startsWith("custom-world:") ? CUSTOM_WORLD_SUCCESS : SUCCESS
      );
      case FAKE_LLM_MALFORMED -> CompletableFuture.completedFuture(
        new GenerationResponse("{not-json", "fake-deterministic-v1", 4, 1)
      );
      case FAKE_LLM_EMPTY -> CompletableFuture.completedFuture(
        new GenerationResponse("", "fake-deterministic-v1", 4, 0)
      );
      case FAKE_LLM_FAILURE -> CompletableFuture.failedFuture(
        new ScenarioModelException("Fake LLM provider failure")
      );
      case FAKE_LLM_FALLBACK -> request.requestNo() == 1
        ? CompletableFuture.failedFuture(new ScenarioModelException("Fake primary route failure"))
        : CompletableFuture.completedFuture(SUCCESS);
      case FAKE_LLM_TIMEOUT -> CompletableFuture.failedFuture(
        new TimeoutException("Fake LLM provider timeout")
      );
      case FAKE_LLM_SLOW -> slowResponse(scenario, cancellation);
      default -> CompletableFuture.failedFuture(new ScenarioModelException("Unsupported Fake LLM scenario"));
    };
  }

  private CompletionStage<GenerationResponse> slowResponse(
    TestScenarioActivation scenario,
    GenerationCancellation cancellation
  ) {
    long delayMs = Long.parseLong(scenario.parameters().getOrDefault("delayMs", "1000"));
    CompletableFuture<GenerationResponse> response = CompletableFuture.supplyAsync(
      () -> SUCCESS,
      CompletableFuture.delayedExecutor(delayMs, TimeUnit.MILLISECONDS)
    );
    cancellation.onCancellation(() -> response.cancel(false));
    return response;
  }
}
