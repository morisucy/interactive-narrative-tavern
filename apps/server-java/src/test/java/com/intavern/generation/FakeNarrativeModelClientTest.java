package com.intavern.generation;

import static org.assertj.core.api.Assertions.assertThat;

import com.intavern.generation.NarrativeModelClient.GenerationRequest;
import com.intavern.generation.NarrativeModelClient.GenerationResponse;
import com.intavern.generation.support.FakeNarrativeModelClient;
import java.time.Duration;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class FakeNarrativeModelClientTest {

  private static final GenerationRequest REQUEST = new GenerationRequest(
    "attempt-1",
    "profile-revision-1",
    "Tell the opening scene"
  );

  @Test
  void returnsConfiguredSuccessfulResponse() throws Exception {
    GenerationResponse expected = new GenerationResponse(
      "{\"narrative\":\"The lantern flickers.\"}",
      "fake-model",
      12,
      8
    );
    FakeNarrativeModelClient client = FakeNarrativeModelClient.success(expected);

    GenerationResponse response = client
      .generate(REQUEST, new GenerationCancellation())
      .toCompletableFuture()
      .get(Duration.ofSeconds(1).toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS);

    assertThat(response).isEqualTo(expected);
  }

  @Test
  void returnsMalformedRawOutputForParserFailureScenarios() throws Exception {
    FakeNarrativeModelClient client = FakeNarrativeModelClient.malformed("{not-json");

    GenerationResponse response = client
      .generate(REQUEST, new GenerationCancellation())
      .toCompletableFuture()
      .get(Duration.ofSeconds(1).toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS);

    assertThat(response.rawOutput()).isEqualTo("{not-json");
  }

  @Test
  void failsWithConfiguredProviderError() {
    IllegalStateException providerFailure = new IllegalStateException("provider unavailable");
    FakeNarrativeModelClient client = FakeNarrativeModelClient.failure(providerFailure);

    org.assertj.core.api.Assertions.assertThatThrownBy(() ->
      client.generate(REQUEST, new GenerationCancellation()).toCompletableFuture().join()
    )
      .isInstanceOf(CompletionException.class)
      .hasCause(providerFailure);
  }

  @Test
  void slowResponseStaysPendingUntilTheTestReleasesIt() {
    GenerationResponse expected = new GenerationResponse("{}", "fake-model", 2, 3);
    FakeNarrativeModelClient client = FakeNarrativeModelClient.slow(expected);

    CompletableFuture<GenerationResponse> response = client
      .generate(REQUEST, new GenerationCancellation())
      .toCompletableFuture();

    assertThat(response).isNotDone();
    client.releaseSlowResponse();
    assertThat(response.join()).isEqualTo(expected);
  }

  @Test
  void explicitCancellationCancelsAnOutstandingResponse() {
    GenerationCancellation cancellation = new GenerationCancellation();
    FakeNarrativeModelClient client = FakeNarrativeModelClient.slow(
      new GenerationResponse("{}", "fake-model", 2, 3)
    );
    CompletableFuture<GenerationResponse> response = client
      .generate(REQUEST, cancellation)
      .toCompletableFuture();

    cancellation.requestCancellation();

    assertThat(response).isCancelled();
  }
}
