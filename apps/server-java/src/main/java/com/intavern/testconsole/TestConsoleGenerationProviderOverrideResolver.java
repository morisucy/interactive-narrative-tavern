package com.intavern.testconsole;

import com.intavern.generation.GenerationProviderOverrideResolver;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Primary
@Component
@Profile({"local", "test"})
@ConditionalOnProperty(name = "intavern.test-console.enabled", havingValue = "true")
public class TestConsoleGenerationProviderOverrideResolver implements GenerationProviderOverrideResolver {

  private final EphemeralProviderRegistry providers;

  public TestConsoleGenerationProviderOverrideResolver(EphemeralProviderRegistry providers) {
    this.providers = providers;
  }

  @Override
  public Optional<String> activeRevisionId(String scope) {
    return providers.resolvedSnapshot(scope).map(EphemeralModelProfile::revisionId);
  }
}
