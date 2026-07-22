package com.intavern.testconsole;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TestConsoleGenerationProviderOverrideResolverTest {

  @Test
  void pinsTheResolvedRevisionAndAddsTheShortChineseAvailabilityContract() {
    EphemeralProviderRegistry providers = mock(EphemeralProviderRegistry.class);
    EphemeralModelProfile profile = new EphemeralModelProfile(
      "test-ephemeral-fixed-revision",
      "TEST_EPHEMERAL",
      "account-1",
      URI.create("https://provider.example/v1"),
      "deepseek-chat",
      Instant.EPOCH,
      Instant.EPOCH.plusSeconds(60)
    );
    when(providers.resolvedSnapshot("account-1")).thenReturn(Optional.of(profile));
    TestConsoleGenerationProviderOverrideResolver resolver =
      new TestConsoleGenerationProviderOverrideResolver(providers);
    String originalPrompt = "Generate the next scene from this exact input.";

    var resolved = resolver.resolveAdventurePrompt("account-1", originalPrompt).orElseThrow();

    assertThat(resolved.revisionId()).isEqualTo("test-ephemeral-fixed-revision");
    assertThat(resolved.prompt())
      .startsWith("Return ONLY one compact raw JSON object.")
      .contains("Use Simplified Chinese and no emoji.")
      .contains("narrative must contain 20-120 Chinese characters.")
      .contains("exactly one distinct non-empty option of 2-20 Chinese characters.")
      .contains("must not exceed 140 Chinese characters.")
      .containsOnlyOnce(originalPrompt)
      .endsWith("Return only the JSON object.");
  }

  @Test
  void doesNotAdaptAPromptWithoutAResolvedTestProvider() {
    EphemeralProviderRegistry providers = mock(EphemeralProviderRegistry.class);
    when(providers.resolvedSnapshot("account-1")).thenReturn(Optional.empty());
    TestConsoleGenerationProviderOverrideResolver resolver =
      new TestConsoleGenerationProviderOverrideResolver(providers);

    assertThat(resolver.resolveAdventurePrompt("account-1", "original prompt")).isEmpty();
  }
}
