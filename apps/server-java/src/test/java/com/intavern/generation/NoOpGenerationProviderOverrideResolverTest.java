package com.intavern.generation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class NoOpGenerationProviderOverrideResolverTest {

  @Test
  void leavesAdventurePromptsUnresolvedWhenNoTestProviderIsEnabled() {
    NoOpGenerationProviderOverrideResolver resolver = new NoOpGenerationProviderOverrideResolver();
    String originalPrompt = "Opening prompt\nwith exact whitespace.\n";

    assertThat(resolver.resolveAdventurePrompt("account-1", originalPrompt)).isEmpty();
    assertThat(resolver.activeRevisionId("account-1")).isEmpty();
  }
}
