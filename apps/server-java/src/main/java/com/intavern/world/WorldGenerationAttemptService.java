package com.intavern.world;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.intavern.adventure.GenerationLeaseLostException;
import com.intavern.adventure.GenerationTransactionService;
import com.intavern.adventure.GenerationAttemptStatus;
import com.intavern.adventure.ProviderRequestStatus;
import com.intavern.adventure.persistence.ProviderRequestRow;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.config.AppProperties;
import com.intavern.generation.GenerationCancellation;
import com.intavern.generation.GenerationPolicyRules;
import com.intavern.generation.NarrativeModelClient;
import com.intavern.world.persistence.EligibleWorldModelRecord;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/** Runs custom-world model work through the same persisted attempt, quota, and job primitives as Adventure generation. */
@Service
public class WorldGenerationAttemptService {

  private final GenerationTransactionService generations;
  private final WorldGenerationAttemptStarter starter;
  private final WorldGenerationAttemptFinalizer finalizer;
  private final ObjectProvider<NarrativeModelClient> modelClients;
  private final ObjectMapper objectMapper;
  private final AppProperties properties;
  private final Clock clock;

  public WorldGenerationAttemptService(
    GenerationTransactionService generations,
    WorldGenerationAttemptStarter starter,
    WorldGenerationAttemptFinalizer finalizer,
    ObjectProvider<NarrativeModelClient> modelClients,
    ObjectMapper objectMapper,
    AppProperties properties,
    Clock clock
  ) {
    this.generations = generations;
    this.starter = starter;
    this.finalizer = finalizer;
    this.modelClients = modelClients;
    this.objectMapper = objectMapper;
    this.properties = properties;
    this.clock = clock;
  }

  public JsonNode generate(
    String accountId,
    EligibleWorldModelRecord model,
    String sourceText,
    String uploadId
  ) {
    String attemptId;
    String leaseOwner = "custom-world:" + UUID.randomUUID();
    String providerScope = "custom-world:" + accountId;
    String prompt = prompt(sourceText);
    try {
      attemptId = starter.start(accountId, model, uploadId, prompt);
    } catch (RuntimeException exception) {
      throw exception;
    }
    Instant now = clock.instant();
    var claim = generations.claimGenerationJob(attemptId, leaseOwner, now, now.plusMillis(leaseDuration()));
    if (claim == null) {
      fail(accountId, attemptId, leaseOwner, "GENERATION_JOB_UNAVAILABLE", "Generation job could not be claimed");
      throw new BusinessException(ErrorCode.CAPABILITY_UNAVAILABLE);
    }
    NarrativeModelClient client = modelClients.getIfAvailable();
    if (client == null) {
      fail(accountId, attemptId, leaseOwner, "MODEL_UNAVAILABLE", "No narrative model route is available");
      throw new BusinessException(ErrorCode.CAPABILITY_UNAVAILABLE, Map.of("capability", "custom-world.model-generation"));
    }
    try {
      GenerationPolicyRules policyRules = generations.generationPolicyRules(attemptId);
      for (int requestNo = 1; requestNo <= policyRules.maxProviderRequests(); requestNo++) {
        var planned = generations.recordProviderRequest(accountId, attemptId, leaseOwner);
        ProviderRequestRow request = generations.latestProviderRequest(attemptId);
        if (request == null || request.requestNo() != planned.requestNo()
          || !generations.startProviderRequest(accountId, attemptId, request.requestNo(), leaseOwner)) {
          throw new GenerationLeaseLostException(attemptId);
        }
        try {
          NarrativeModelClient.GenerationResponse response = client.generate(
            new NarrativeModelClient.GenerationRequest(
              attemptId,
              request.ephemeralModelProfileRevisionId() == null
                ? model.modelProfileRevisionId()
                : request.ephemeralModelProfileRevisionId(),
              prompt, providerScope,
              request.requestNo(), request.providerRouteCode()
            ), new GenerationCancellation()
          ).toCompletableFuture().orTimeout(properties.llm().requestTimeoutMs(), TimeUnit.MILLISECONDS).join();
          generations.recordProviderResponse(accountId, attemptId, request.requestNo(), response, leaseOwner);
          if ((long) response.promptTokens() + response.completionTokens() > model.maxTokensPerAttempt()) {
            generations.recordProviderFailure(
              accountId, attemptId, request.requestNo(), ProviderRequestStatus.FAILED,
              "MODEL_TOKEN_LIMIT_EXCEEDED", leaseOwner
            );
            if (requestNo == policyRules.maxProviderRequests()) throw new BusinessException(ErrorCode.QUOTA_EXCEEDED);
            continue;
          }
          JsonNode manifest = parseManifest(response.rawOutput());
          finalizer.succeed(
            accountId, attemptId, leaseOwner, request.requestNo(), response.providerModel(),
            response.promptTokens(), response.completionTokens()
          );
          return manifest;
        } catch (CompletionException exception) {
          boolean timedOut = hasCause(exception, TimeoutException.class);
          generations.recordProviderFailure(
            accountId, attemptId, request.requestNo(),
            timedOut ? ProviderRequestStatus.TIMED_OUT : ProviderRequestStatus.FAILED,
            timedOut ? "MODEL_TIMEOUT" : "MODEL_FAILURE", leaseOwner
          );
          if (requestNo == policyRules.maxProviderRequests()) throw new BusinessException(ErrorCode.CAPABILITY_UNAVAILABLE);
        } catch (IllegalArgumentException exception) {
          generations.recordProviderFailure(
            accountId, attemptId, request.requestNo(), ProviderRequestStatus.INVALID_OUTPUT,
            "WORLD_MANIFEST_INVALID", leaseOwner
          );
          if (requestNo == policyRules.maxProviderRequests()) throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
      }
      throw new BusinessException(ErrorCode.CAPABILITY_UNAVAILABLE);
    } catch (RuntimeException exception) {
      fail(accountId, attemptId, leaseOwner, "WORLD_GENERATION_FAILED", safeMessage(exception.getMessage()));
      throw exception;
    }
  }

  private void fail(String accountId, String attemptId, String leaseOwner, String code, String message) {
    try {
      finalizer.fail(accountId, attemptId, leaseOwner, code, safeMessage(message));
    } catch (RuntimeException ignored) {
      // Preserve the original capability or validation failure; recovery can reconcile an orphaned reservation.
    }
  }

  private JsonNode parseManifest(String raw) {
    try {
      int start = raw.indexOf('{');
      int end = raw.lastIndexOf('}');
      if (start < 0 || end <= start) throw new IllegalArgumentException("Model did not return a JSON World manifest");
      JsonNode parsed = objectMapper.readTree(raw.substring(start, end + 1));
      return parsed.has("manifest") && parsed.path("manifest").isObject() ? parsed.path("manifest") : parsed;
    } catch (Exception exception) {
      throw new IllegalArgumentException("Model output was not a valid World manifest", exception);
    }
  }

  private long leaseDuration() {
    return Math.max(properties.llm().requestTimeoutMs() * 2L + 30_000L, 120_000L);
  }

  private String prompt(String sourceText) {
    return "Convert this user World description into exactly one JSON object matching intavern.world.v1."
      + " Preserve setting, generate bounded safe rules, valid choices, events, and endings.\n\n"
      + sourceText;
  }

  private boolean hasCause(Throwable error, Class<? extends Throwable> type) {
    Throwable current = error;
    while (current != null) {
      if (type.isInstance(current)) return true;
      current = current.getCause();
    }
    return false;
  }

  private String safeMessage(String message) {
    if (message == null || message.isBlank()) return "World generation failed";
    return message.substring(0, Math.min(message.length(), 500));
  }
}
