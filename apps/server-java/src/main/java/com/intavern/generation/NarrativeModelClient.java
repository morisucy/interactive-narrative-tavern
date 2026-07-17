package com.intavern.generation;

import java.util.concurrent.CompletionStage;

/** External model boundary. Responses remain untrusted until Adventure Rules validate them. */
public interface NarrativeModelClient {

  CompletionStage<GenerationResponse> generate(
    GenerationRequest request,
    GenerationCancellation cancellation
  );

  record GenerationRequest(
    String attemptId,
    String modelProfileRevisionId,
    String prompt,
    String scenarioScope,
    int requestNo,
    String providerRouteCode
  ) {
    public GenerationRequest(String attemptId, String modelProfileRevisionId, String prompt) {
      this(attemptId, modelProfileRevisionId, prompt, "global", 1, "default");
    }

    public GenerationRequest(
      String attemptId,
      String modelProfileRevisionId,
      String prompt,
      String scenarioScope
    ) {
      this(attemptId, modelProfileRevisionId, prompt, scenarioScope, 1, "default");
    }
  }

  record GenerationResponse(
    String rawOutput,
    String providerModel,
    int promptTokens,
    int completionTokens
  ) {
  }
}
