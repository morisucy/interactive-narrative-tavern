package com.intavern.adventure;

import com.intavern.adventure.AdventurePayloads.GenerationAttemptPayload;
import com.intavern.adventure.persistence.GenerationAttemptRow;
import com.intavern.adventure.persistence.ProviderRequestRow;
import com.intavern.config.AppProperties;
import com.intavern.generation.GenerationCancellation;
import com.intavern.generation.GenerationExecutionFaults;
import com.intavern.generation.GenerationExecutionRegistry;
import com.intavern.generation.GenerationPolicyRules;
import com.intavern.generation.NarrativeModelClient;
import com.intavern.generation.SimulatedGenerationCrashException;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
public class AdventureGenerationExecutor {

  private final AdventureTransactionService adventures;
  private final GenerationTransactionService generations;
  private final ObjectProvider<NarrativeModelClient> modelClients;
  private final NarrativeProposalParser proposalParser;
  private final GenerationExecutionRegistry executions;
  private final GenerationExecutionFaults faults;
  private final long requestTimeoutMs;

  public AdventureGenerationExecutor(
    AdventureTransactionService adventures,
    GenerationTransactionService generations,
    ObjectProvider<NarrativeModelClient> modelClients,
    NarrativeProposalParser proposalParser,
    GenerationExecutionRegistry executions,
    ObjectProvider<GenerationExecutionFaults> faults,
    AppProperties appProperties
  ) {
    this.adventures = adventures;
    this.generations = generations;
    this.modelClients = modelClients;
    this.proposalParser = proposalParser;
    this.executions = executions;
    this.faults = faults.getIfAvailable(() -> new GenerationExecutionFaults() {
      @Override
      public void beforeProviderCall(String attemptId, String scenarioScope) {
      }

      @Override
      public void afterProviderStart(String attemptId, String scenarioScope) {
      }

      @Override
      public void afterProviderResponse(String attemptId, String scenarioScope) {
      }
    });
    this.requestTimeoutMs = appProperties.llm().requestTimeoutMs();
  }

  public GenerationAttemptPayload execute(
    String attemptId,
    boolean recoveredDelivery,
    String leaseOwner
  ) {
    GenerationAttemptRow work = generations.generationWork(attemptId);
    if (GenerationAttemptStatus.fromPersistence(work.status()).isTerminal()) {
      return adventures.attemptResult(work.accountId(), attemptId);
    }
    NarrativeModelClient modelClient = modelClients.getIfAvailable();
    if (modelClient == null) {
      return fail(
        work, GenerationAttemptStatus.FAILED, "MODEL_UNAVAILABLE",
        "No narrative model route is available", leaseOwner
      );
    }
    GenerationCancellation cancellation = executions.register(attemptId);
    try {
      return executeRegistered(work, recoveredDelivery, modelClient, cancellation, leaseOwner);
    } finally {
      executions.unregister(attemptId, cancellation);
    }
  }

  private GenerationAttemptPayload executeRegistered(
    GenerationAttemptRow initialWork,
    boolean recoveredDelivery,
    NarrativeModelClient modelClient,
    GenerationCancellation cancellation,
    String leaseOwner
  ) {
    GenerationAttemptRow work = initialWork;
    boolean recovered = recoveredDelivery;
    GenerationPolicyRules policyRules = generations.generationPolicyRules(
      initialWork.attemptId()
    );
    while (true) {
      work = generations.generationWork(work.attemptId());
      if (GenerationAttemptStatus.fromPersistence(work.status()).isTerminal()) {
        return adventures.attemptResult(work.accountId(), work.attemptId());
      }
      ProviderRequestRow providerRequest = generations.latestProviderRequest(work.attemptId());
      if (providerRequest != null
        && ProviderRequestStatus.fromPersistence(providerRequest.status()) == ProviderRequestStatus.RECEIVED) {
        NarrativeModelClient.GenerationResponse response = response(providerRequest);
        faults.afterProviderResponse(work.attemptId(), work.accountId());
        GenerationAttemptPayload result = validateAndCommit(
          work, providerRequest, response, policyRules, leaseOwner
        );
        if (result != null) {
          return result;
        }
        recovered = false;
        continue;
      }
      if (providerRequest != null
        && ProviderRequestStatus.fromPersistence(providerRequest.status()) == ProviderRequestStatus.STARTED
        && recovered) {
        boolean abandoned = generations.abandonUncertainProviderRequest(
          work.accountId(), work.attemptId(), providerRequest.requestNo(), leaseOwner
        );
        if (!abandoned) {
          continue;
        }
        return fail(
          work,
          GenerationAttemptStatus.FAILED,
          "RECOVERY_UNCERTAIN_PROVIDER",
          "Provider outcome was unknown after worker recovery",
          leaseOwner
        );
      }
      if (providerRequest == null
        || ProviderRequestStatus.fromPersistence(providerRequest.status()).isFinished()) {
        if (work.providerRequestCount() >= policyRules.maxProviderRequests()) {
          return fail(
            work, GenerationAttemptStatus.FAILED, "MODEL_FAILURE", "Narrative model failed", leaseOwner
          );
        }
        ProviderRequestStart planned = generations.recordProviderRequest(
          work.accountId(), work.attemptId(), leaseOwner
        );
        providerRequest = generations.latestProviderRequest(work.attemptId());
        if (providerRequest == null || providerRequest.requestNo() != planned.requestNo()) {
          throw new IllegalStateException("Planned provider request could not be reloaded");
        }
      }
      if (ProviderRequestStatus.fromPersistence(providerRequest.status()) != ProviderRequestStatus.PLANNED) {
        return fail(
          work,
          GenerationAttemptStatus.FAILED,
          "RECOVERY_INVALID_JOB_STATE",
          "Generation Job could not determine a safe provider action",
          leaseOwner
        );
      }

      faults.beforeProviderCall(work.attemptId(), work.accountId());
      if (!generations.startProviderRequest(
        work.accountId(), work.attemptId(), providerRequest.requestNo(), leaseOwner
      )) {
        return adventures.attemptResult(work.accountId(), work.attemptId());
      }
      faults.afterProviderStart(work.attemptId(), work.accountId());
      try {
        NarrativeModelClient.GenerationResponse generation = modelClient.generate(
          new NarrativeModelClient.GenerationRequest(
            work.attemptId(), effectiveModelProfileRevisionId(work, providerRequest),
            work.promptSnapshot(), work.accountId(),
            providerRequest.requestNo(), providerRequest.providerRouteCode()
          ),
          cancellation
        ).toCompletableFuture().orTimeout(requestTimeoutMs, TimeUnit.MILLISECONDS).join();
        if (generation == null) {
          throw new IllegalStateException("Narrative model returned no response");
        }
        generations.recordProviderResponse(
          work.accountId(), work.attemptId(), providerRequest.requestNo(), generation, leaseOwner
        );
        faults.afterProviderResponse(work.attemptId(), work.accountId());
        GenerationAttemptPayload result = validateAndCommit(
          work, providerRequest, generation, policyRules, leaseOwner
        );
        if (result != null) {
          return result;
        }
      } catch (CancellationException exception) {
        return adventures.attemptResult(work.accountId(), work.attemptId());
      } catch (CompletionException exception) {
        if (cancellation.isCancellationRequested()) {
          return adventures.attemptResult(work.accountId(), work.attemptId());
        }
        boolean timedOut = hasCause(exception, TimeoutException.class);
        generations.recordProviderFailure(
          work.accountId(), work.attemptId(), providerRequest.requestNo(),
          timedOut ? ProviderRequestStatus.TIMED_OUT : ProviderRequestStatus.FAILED,
          timedOut ? "MODEL_TIMEOUT" : "MODEL_FAILURE",
          leaseOwner
        );
        work = generations.generationWork(work.attemptId());
        if (work.providerRequestCount() >= policyRules.maxProviderRequests()) {
          return fail(
            work,
            timedOut ? GenerationAttemptStatus.TIMED_OUT : GenerationAttemptStatus.FAILED,
            timedOut ? "MODEL_TIMEOUT" : "MODEL_FAILURE",
            "Narrative model failed",
            leaseOwner
          );
        }
      } catch (SimulatedGenerationCrashException exception) {
        throw exception;
      } catch (RuntimeException exception) {
        generations.recordProviderFailure(
          work.accountId(), work.attemptId(), providerRequest.requestNo(),
          ProviderRequestStatus.FAILED, "MODEL_FAILURE", leaseOwner
        );
        work = generations.generationWork(work.attemptId());
        if (work.providerRequestCount() >= policyRules.maxProviderRequests()) {
          return fail(
            work, GenerationAttemptStatus.FAILED, "MODEL_FAILURE", "Narrative model failed", leaseOwner
          );
        }
      }
      recovered = false;
    }
  }

  private String effectiveModelProfileRevisionId(
    GenerationAttemptRow work,
    ProviderRequestRow providerRequest
  ) {
    return providerRequest.ephemeralModelProfileRevisionId() == null
      ? work.modelProfileRevisionId()
      : providerRequest.ephemeralModelProfileRevisionId();
  }

  private GenerationAttemptPayload validateAndCommit(
    GenerationAttemptRow work,
    ProviderRequestRow providerRequest,
    NarrativeModelClient.GenerationResponse response,
    GenerationPolicyRules policyRules,
    String leaseOwner
  ) {
    if ((long) response.promptTokens() + response.completionTokens() > work.reservedTokens()) {
      generations.recordProviderFailure(
        work.accountId(), work.attemptId(), providerRequest.requestNo(),
        ProviderRequestStatus.FAILED, "MODEL_TOKEN_LIMIT_EXCEEDED", leaseOwner
      );
      GenerationAttemptRow refreshed = generations.generationWork(work.attemptId());
      if (refreshed.providerRequestCount() >= policyRules.maxProviderRequests()) {
        return fail(
          refreshed,
          GenerationAttemptStatus.FAILED,
          "MODEL_TOKEN_LIMIT_EXCEEDED",
          "Narrative model exceeded the reserved token ceiling",
          leaseOwner
        );
      }
      return null;
    }
    try {
      NarrativeProposalParser.NarrativeProposal proposal = proposalParser.parse(response.rawOutput());
      return "OPENING".equals(work.kind())
        ? adventures.completeOpening(
          work.accountId(), work.attemptId(), proposal, response,
          work.requestTraceId(), providerRequest.requestNo(), leaseOwner
        )
        : adventures.completeIntent(
          work.accountId(), work.attemptId(), proposal, response,
          work.requestTraceId(), providerRequest.requestNo(), leaseOwner
        );
    } catch (NarrativeProposalParser.InvalidNarrativeProposalException
      | AdventureRules.InvalidRuleInputException exception) {
      generations.recordProviderFailure(
        work.accountId(), work.attemptId(), providerRequest.requestNo(),
        ProviderRequestStatus.INVALID_OUTPUT, "NARRATIVE_PROPOSAL_INVALID", leaseOwner
      );
      GenerationAttemptRow refreshed = generations.generationWork(work.attemptId());
      if (refreshed.providerRequestCount() >= policyRules.maxProviderRequests()) {
        return fail(
          refreshed,
          GenerationAttemptStatus.INVALID_OUTPUT,
          "NARRATIVE_PROPOSAL_INVALID",
          "Narrative proposal did not satisfy the pinned Adventure Rules",
          leaseOwner
        );
      }
      return null;
    }
  }

  private GenerationAttemptPayload fail(
    GenerationAttemptRow work,
    GenerationAttemptStatus status,
    String code,
    String message,
    String leaseOwner
  ) {
    generations.failAttempt(
      work.accountId(), work.attemptId(), status, code, message, leaseOwner
    );
    return adventures.attemptResult(work.accountId(), work.attemptId());
  }

  private NarrativeModelClient.GenerationResponse response(ProviderRequestRow row) {
    return new NarrativeModelClient.GenerationResponse(
      row.rawResponseText(),
      row.providerModel(),
      row.promptTokens() == null ? 0 : row.promptTokens(),
      row.completionTokens() == null ? 0 : row.completionTokens()
    );
  }

  private boolean hasCause(Throwable throwable, Class<? extends Throwable> type) {
    Throwable current = throwable;
    while (current != null) {
      if (type.isInstance(current)) {
        return true;
      }
      current = current.getCause();
    }
    return false;
  }
}
