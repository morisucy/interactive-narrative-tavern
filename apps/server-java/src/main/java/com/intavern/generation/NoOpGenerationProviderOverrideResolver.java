package com.intavern.generation;

import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class NoOpGenerationProviderOverrideResolver implements GenerationProviderOverrideResolver {

  @Override
  public Optional<String> activeRevisionId(String scope) {
    return Optional.empty();
  }

  @Override
  public Optional<ResolvedProviderPrompt> resolveAdventurePrompt(String scope, String prompt) {
    return Optional.empty();
  }
}
