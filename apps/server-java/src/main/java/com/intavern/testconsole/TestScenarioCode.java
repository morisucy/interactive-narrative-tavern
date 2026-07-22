package com.intavern.testconsole;

import java.util.Set;

public enum TestScenarioCode {
  EMAIL_VERIFICATION_BYPASS("Identity", Set.of()),
  CLOCK_FIXED("Identity", Set.of("instant")),
  FAKE_LLM_SUCCESS("Model", Set.of()),
  FAKE_LLM_MALFORMED("Model", Set.of()),
  FAKE_LLM_EMPTY("Model", Set.of()),
  FAKE_LLM_FAILURE("Model", Set.of()),
  FAKE_LLM_FALLBACK("Model", Set.of()),
  FAKE_LLM_TIMEOUT("Model", Set.of()),
  FAKE_LLM_SLOW("Model", Set.of("delayMs")),
  GENERATION_CANCEL_PENDING("Generation", Set.of()),
  GENERATION_DISCONNECT("Generation", Set.of("delayMs")),
  GENERATION_CANCEL_COMMIT_RACE("Generation", Set.of("delayMs")),
  GENERATION_DUPLICATE_REDELIVERY("Job Runner", Set.of()),
  GENERATION_HANDLER_FAILURE("Job Runner", Set.of()),
  GENERATION_CRASH_BEFORE_CALL("Job Runner", Set.of()),
  GENERATION_CRASH_AFTER_PROVIDER_START("Job Runner", Set.of()),
  GENERATION_CRASH_AFTER_RESPONSE("Job Runner", Set.of()),
  MAIL_TRANSIENT_FAILURE("Mail", Set.of()),
  MAIL_PERMANENT_FAILURE("Mail", Set.of()),
  MAIL_INDETERMINATE("Mail", Set.of()),
  BROWSER_OLLAMA("Model", Set.of("baseUrl", "model")),
  BROWSER_LM_STUDIO("Model", Set.of("baseUrl", "model"));

  private final String category;
  private final Set<String> allowedParameters;

  TestScenarioCode(String category, Set<String> allowedParameters) {
    this.category = category;
    this.allowedParameters = allowedParameters;
  }

  public String category() {
    return category;
  }

  public Set<String> allowedParameters() {
    return allowedParameters;
  }

  public boolean isFakeModelScenario() {
    return name().startsWith("FAKE_LLM_");
  }

  public boolean isBrowserModelScenario() {
    return this == BROWSER_OLLAMA || this == BROWSER_LM_STUDIO;
  }

  public boolean isMailFailureScenario() {
    return this == MAIL_TRANSIENT_FAILURE
      || this == MAIL_PERMANENT_FAILURE
      || this == MAIL_INDETERMINATE;
  }
}
