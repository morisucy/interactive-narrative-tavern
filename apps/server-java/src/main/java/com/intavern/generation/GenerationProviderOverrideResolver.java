package com.intavern.generation;

import java.util.Optional;

/** Resolves a local/test-only provider revision without exposing its credential to core generation. */
public interface GenerationProviderOverrideResolver {

  Optional<String> activeRevisionId(String scope);

  Optional<ResolvedProviderPrompt> resolveAdventurePrompt(String scope, String prompt);

  record ResolvedProviderPrompt(String revisionId, String prompt) {
  }
}
