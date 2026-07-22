package com.intavern.testconsole;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.intavern.generation.GenerationCancellation;
import com.intavern.generation.NarrativeModelClient.GenerationRequest;
import com.intavern.generation.NarrativeModelClient.GenerationResponse;
import java.net.InetAddress;
import java.time.Instant;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.Test;

class EphemeralNarrativeModelClientTest {

  @Test
  void generatesThroughTheCurrentlyConfiguredExpiringModelProfile() throws Exception {
    ModelEndpointPolicy policy = new ModelEndpointPolicy(host -> new InetAddress[] {
      InetAddress.getByAddress(new byte[] { 8, 8, 8, 8 })
    });
    EphemeralProviderRegistry registry = new EphemeralProviderRegistry(
      () -> Instant.parse("2026-07-16T00:00:00Z"),
      policy
    );
    EphemeralModelProfile profile = registry.configure(
      "global",
      "https://provider.example/v1",
      "test-model",
      "memory-secret".toCharArray(),
      60
    );
    EphemeralNarrativeModelClient client = new EphemeralNarrativeModelClient(
      registry,
      new SuccessfulTransport()
    );

    GenerationResponse response = client.generate(
      new GenerationRequest("attempt-1", profile.revisionId(), "Tell the story", "global"),
      new GenerationCancellation()
    ).toCompletableFuture().join();

    assertThat(response.rawOutput()).isEqualTo("{\"narrative\":\"Generated\"}");
    assertThat(response.providerModel()).isEqualTo("test-model");
    assertThat(registry.snapshot("global").orElseThrow().toString()).doesNotContain("memory-secret");
  }

  @Test
  void rejectsAPinnedAttemptAfterTheProviderIsReconfiguredInsteadOfUsingTheNewCredential() throws Exception {
    ModelEndpointPolicy policy = new ModelEndpointPolicy(host -> new InetAddress[] {
      InetAddress.getByAddress(new byte[] { 8, 8, 4, 4 })
    });
    EphemeralProviderRegistry registry = new EphemeralProviderRegistry(Instant::now, policy);
    EphemeralModelProfile original = registry.configure(
      "global", "https://provider.example/v1", "original-model", "original-key".toCharArray(), 60
    );
    registry.configure(
      "global", "https://provider.example/v1", "replacement-model", "replacement-key".toCharArray(), 60,
      original.revisionId()
    );
    EphemeralNarrativeModelClient client = new EphemeralNarrativeModelClient(
      registry,
      new SuccessfulTransport()
    );

    assertThatThrownBy(() -> client.generate(
      new GenerationRequest("attempt-1", original.revisionId(), "Prompt", "global"),
      new GenerationCancellation()
    ).toCompletableFuture().join())
      .isInstanceOf(CompletionException.class)
      .hasCauseInstanceOf(ScenarioModelException.class)
      .hasRootCauseMessage("Pinned temporary Model Profile is not active");
  }

  @Test
  void rejectsAPinnedAttemptAfterItsCredentialIsDisabled() throws Exception {
    ModelEndpointPolicy policy = new ModelEndpointPolicy(host -> new InetAddress[] {
      InetAddress.getByAddress(new byte[] { 8, 8, 4, 4 })
    });
    EphemeralProviderRegistry registry = new EphemeralProviderRegistry(Instant::now, policy);
    EphemeralModelProfile original = registry.configure(
      "global", "https://provider.example/v1", "original-model", "original-key".toCharArray(), 60
    );
    registry.disable("global", original.revisionId());
    EphemeralNarrativeModelClient client = new EphemeralNarrativeModelClient(
      registry,
      new SuccessfulTransport()
    );

    assertThatThrownBy(() -> client.generate(
      new GenerationRequest("attempt-1", original.revisionId(), "Prompt", "global"),
      new GenerationCancellation()
    ).toCompletableFuture().join())
      .isInstanceOf(CompletionException.class)
      .hasCauseInstanceOf(ScenarioModelException.class)
      .hasRootCauseMessage("Pinned temporary Model Profile is not active");
  }

  private static final class SuccessfulTransport implements EphemeralProviderTransport {
    @Override
    public EphemeralProviderProbe probe(EphemeralModelProfile profile, char[] credential) {
      return new EphemeralProviderProbe(profile.revisionId(), profile.model(), 200, 1);
    }

    @Override
    public GenerationResponse generate(
      EphemeralModelProfile profile,
      char[] credential,
      String prompt,
      GenerationCancellation cancellation
    ) {
      assertThat(new String(credential)).isEqualTo("memory-secret");
      return new GenerationResponse("{\"narrative\":\"Generated\"}", profile.model(), 5, 7);
    }
  }
}
