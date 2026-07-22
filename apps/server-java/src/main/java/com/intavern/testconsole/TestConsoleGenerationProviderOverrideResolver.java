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

  private static final String AVAILABILITY_RESPONSE_CONTRACT = """
    Return ONLY one compact raw JSON object. No Markdown, code fence, explanation, or extra fields.
    Schema: {"narrative":"...","choices":["..."]}.
    Use Simplified Chinese and no emoji.
    narrative must contain 20-120 Chinese characters.
    choices must contain exactly one distinct non-empty option of 2-20 Chinese characters.
    The combined narrative and choice text must not exceed 140 Chinese characters.
    """;

  private final EphemeralProviderRegistry providers;

  public TestConsoleGenerationProviderOverrideResolver(EphemeralProviderRegistry providers) {
    this.providers = providers;
  }

  @Override
  public Optional<String> activeRevisionId(String scope) {
    return providers.resolvedSnapshot(scope).map(EphemeralModelProfile::revisionId);
  }

  @Override
  public Optional<ResolvedProviderPrompt> resolveAdventurePrompt(String scope, String prompt) {
    return providers.resolvedSnapshot(scope).map(profile -> new ResolvedProviderPrompt(
      profile.revisionId(),
      AVAILABILITY_RESPONSE_CONTRACT + "\n" + prompt + "\nReturn only the JSON object."
    ));
  }
}
