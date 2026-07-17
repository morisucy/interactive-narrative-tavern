package com.intavern.generation;

/** Optional non-production crash boundary used by predefined Test Scenarios. */
public interface GenerationExecutionFaults {

  void beforeProviderCall(String attemptId, String scenarioScope);

  void afterProviderStart(String attemptId, String scenarioScope);

  void afterProviderResponse(String attemptId, String scenarioScope);
}
