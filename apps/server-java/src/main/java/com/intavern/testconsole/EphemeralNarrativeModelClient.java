package com.intavern.testconsole;

import com.intavern.generation.GenerationCancellation;
import com.intavern.generation.NarrativeModelClient;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile({"local", "test"})
@ConditionalOnProperty(name = "intavern.test-console.enabled", havingValue = "true")
public class EphemeralNarrativeModelClient implements NarrativeModelClient {

  private final EphemeralProviderRegistry registry;
  private final EphemeralProviderTransport transport;

  public EphemeralNarrativeModelClient(
    EphemeralProviderRegistry registry,
    EphemeralProviderTransport transport
  ) {
    this.registry = registry;
    this.transport = transport;
  }

  @Override
  public CompletionStage<GenerationResponse> generate(
    GenerationRequest request,
    GenerationCancellation cancellation
  ) {
    CompletableFuture<GenerationResponse> result = CompletableFuture.supplyAsync(() ->
      registry.withConfigured(request.scenarioScope(), (profile, credential) -> {
        if (!profile.revisionId().equals(request.modelProfileRevisionId())) {
          throw new ScenarioModelException("Generation Attempt did not pin the active temporary Model Profile");
        }
        return transport.generate(profile, credential, request.prompt(), cancellation);
      }).orElseThrow(() -> new ScenarioModelException("Temporary Model Profile is not active"))
    );
    cancellation.onCancellation(() -> result.cancel(false));
    return result;
  }
}
