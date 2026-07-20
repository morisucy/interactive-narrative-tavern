package com.intavern.adventure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.intavern.adventure.persistence.AdventureMapper;
import com.intavern.generation.GenerationPolicyRules;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class GenerationTransactionServiceTest {

  private final AdventureMapper mapper = mock(AdventureMapper.class);
  private final GenerationTransactionService service = new GenerationTransactionService(
    mapper, new ObjectMapper(), Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)
  );

  @Test
  void readsThePinnedIntegerProviderRequestLimit() {
    when(mapper.findGenerationPolicyRulesForAttempt("attempt-1"))
      .thenReturn("{\"maxProviderRequests\":1,\"requiresStructuredOutput\":true}");

    assertThat(service.generationPolicyRules("attempt-1").maxProviderRequests()).isEqualTo(1);
  }

  @Test
  void rejectsDecimalLimitsBeforeAJobCanUseThePolicy() {
    when(mapper.findGenerationPolicyRulesForAttempt("attempt-1"))
      .thenReturn("{\"maxProviderRequests\":1.0,\"requiresStructuredOutput\":true}");

    assertThatThrownBy(() -> service.generationPolicyRules("attempt-1"))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Pinned Generation Policy rules are invalid");
  }

  @Test
  void rejectsUnknownPinnedRulesInsteadOfAllowingRuntimeDrift() {
    when(mapper.findGenerationPolicyRulesForAttempt("attempt-1"))
      .thenReturn("{\"maxProviderRequests\":1,\"requiresStructuredOutput\":true,\"apiKey\":\"secret\"}");

    assertThatThrownBy(() -> service.generationPolicyRules("attempt-1"))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Pinned Generation Policy rules are invalid");
  }

  @Test
  void rejectsFloatingPointRuleTokensAtTheHttpBoundary() {
    ObjectMapper json = new ObjectMapper();

    assertThatThrownBy(() -> json.readValue(
      "{\"maxProviderRequests\":1.0,\"requiresStructuredOutput\":true}",
      GenerationPolicyRules.class
    )).isInstanceOf(InvalidFormatException.class);
  }
}
