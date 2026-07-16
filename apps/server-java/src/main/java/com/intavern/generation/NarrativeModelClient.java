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
    String scenarioScope
  ) {
    public GenerationRequest(String attemptId, String modelProfileRevisionId, String prompt) {
      this(attemptId, modelProfileRevisionId, prompt, "global");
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
