package com.intavern.generation.support;

import com.intavern.generation.GenerationCancellation;
import com.intavern.generation.NarrativeModelClient;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

public final class FakeNarrativeModelClient implements NarrativeModelClient {

  private final GenerationResponse response;
  private final RuntimeException failure;
  private final CompletableFuture<GenerationResponse> slowResponse;

  private FakeNarrativeModelClient(
    GenerationResponse response,
    RuntimeException failure,
    CompletableFuture<GenerationResponse> slowResponse
  ) {
    this.response = response;
    this.failure = failure;
    this.slowResponse = slowResponse;
  }

  public static FakeNarrativeModelClient success(GenerationResponse response) {
    return new FakeNarrativeModelClient(response, null, null);
  }

  public static FakeNarrativeModelClient malformed(String rawOutput) {
    return success(new GenerationResponse(rawOutput, "fake-model", 0, 0));
  }

  public static FakeNarrativeModelClient failure(RuntimeException failure) {
    return new FakeNarrativeModelClient(null, failure, null);
  }

  public static FakeNarrativeModelClient slow(GenerationResponse response) {
    return new FakeNarrativeModelClient(response, null, new CompletableFuture<>());
  }

  public void releaseSlowResponse() {
    if (slowResponse == null) {
      throw new IllegalStateException("Fake is not configured for a slow response");
    }
    slowResponse.complete(response);
  }

  @Override
  public CompletionStage<GenerationResponse> generate(
    GenerationRequest request,
    GenerationCancellation cancellation
  ) {
    if (failure != null) {
      return CompletableFuture.failedFuture(failure);
    }
    if (slowResponse != null) {
      cancellation.onCancellation(() -> slowResponse.cancel(false));
      return slowResponse;
    }
    return CompletableFuture.completedFuture(response);
  }
}
