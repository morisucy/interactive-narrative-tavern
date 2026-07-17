package com.intavern.adventure;

import com.intavern.adventure.AdventurePayloads.AdventurePayload;
import com.intavern.adventure.AdventurePayloads.AdventureOptionPayload;
import com.intavern.adventure.AdventurePayloads.OpeningAttemptPayload;
import com.intavern.adventure.AdventureTransactionService.OpeningStart;
import com.intavern.adventure.AdventureTransactionService.IntentStart;
import com.intavern.adventure.dto.CreateAdventureRequest;
import com.intavern.adventure.dto.StartOpeningRequest;
import com.intavern.adventure.dto.SubmitIntentRequest;
import com.intavern.config.AppProperties;
import com.intavern.generation.GenerationCancellation;
import com.intavern.generation.NarrativeModelClient;
import com.intavern.security.AuthenticatedPrincipal;
import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

@Service
public class AdventureService {

  private final AdventureTransactionService transactions;
  private final ObjectProvider<NarrativeModelClient> modelClients;
  private final OpeningProposalParser proposalParser;
  private final long requestTimeoutMs;

  public AdventureService(
    AdventureTransactionService transactions,
    ObjectProvider<NarrativeModelClient> modelClients,
    OpeningProposalParser proposalParser,
    AppProperties appProperties
  ) {
    this.transactions = transactions;
    this.modelClients = modelClients;
    this.proposalParser = proposalParser;
    this.requestTimeoutMs = appProperties.llm().requestTimeoutMs();
  }

  public AdventurePayload createDraft(AuthenticatedPrincipal principal, CreateAdventureRequest request) {
    return transactions.createDraft(principal, request);
  }

  public AdventurePayload detail(AuthenticatedPrincipal principal, String adventureId) {
    return transactions.detail(principal.accountId(), adventureId);
  }

  public List<AdventurePayload> list(AuthenticatedPrincipal principal) {
    return transactions.list(principal.accountId());
  }

  public List<AdventureOptionPayload> options(AuthenticatedPrincipal principal) {
    return transactions.options(principal);
  }

  public OpeningAttemptPayload startOpening(
    AuthenticatedPrincipal principal,
    String adventureId,
    StartOpeningRequest request,
    String traceId
  ) {
    OpeningStart start = transactions.startOpening(principal, adventureId, request);
    if (!start.shouldGenerate()) {
      return transactions.openingResult(principal.accountId(), start.attemptId());
    }
    NarrativeModelClient modelClient = modelClients.getIfAvailable();
    if (modelClient == null) {
      return transactions.failOpening(
        principal,
        start.attemptId(),
        "FAILED",
        "MODEL_UNAVAILABLE",
        "No narrative model route is available"
      );
    }
    NarrativeModelClient.GenerationResponse generation;
    OpeningProposalParser.OpeningProposal proposal;
    try {
      generation = modelClient.generate(
        new NarrativeModelClient.GenerationRequest(
          start.attemptId(),
          start.modelProfileRevisionId(),
          start.prompt(),
          principal.accountId()
        ),
        new GenerationCancellation()
      ).toCompletableFuture().orTimeout(requestTimeoutMs, TimeUnit.MILLISECONDS).join();
      if (generation == null) {
        throw new IllegalStateException("Narrative model returned no response");
      }
      proposal = proposalParser.parse(generation.rawOutput());
    } catch (OpeningProposalParser.InvalidNarrativeProposalException exception) {
      return transactions.failOpening(
        principal,
        start.attemptId(),
        "INVALID_OUTPUT",
        "NARRATIVE_PROPOSAL_INVALID",
        "Narrative proposal did not match the opening contract"
      );
    } catch (CompletionException exception) {
      if (hasCause(exception, TimeoutException.class)) {
        return transactions.failOpening(
          principal,
          start.attemptId(),
          "TIMED_OUT",
          "MODEL_TIMEOUT",
          "Narrative model timed out"
        );
      }
      return transactions.failOpening(
        principal,
        start.attemptId(),
        "FAILED",
        "MODEL_FAILURE",
        "Narrative model failed"
      );
    } catch (RuntimeException exception) {
      return transactions.failOpening(
        principal,
        start.attemptId(),
        "FAILED",
        "MODEL_FAILURE",
        "Narrative model failed"
      );
    }
    return transactions.completeOpening(principal, start.attemptId(), proposal, generation, traceId);
  }

  public OpeningAttemptPayload submitIntent(
    AuthenticatedPrincipal principal,
    String adventureId,
    SubmitIntentRequest request,
    String traceId
  ) {
    IntentStart start = transactions.startIntent(principal, adventureId, request);
    if (!start.shouldGenerate()) {
      return transactions.openingResult(principal.accountId(), start.attemptId());
    }
    NarrativeModelClient modelClient = modelClients.getIfAvailable();
    if (modelClient == null) {
      return transactions.failOpening(
        principal, start.attemptId(), "FAILED", "MODEL_UNAVAILABLE", "No narrative model route is available"
      );
    }
    NarrativeModelClient.GenerationResponse generation;
    OpeningProposalParser.OpeningProposal proposal;
    try {
      generation = modelClient.generate(
        new NarrativeModelClient.GenerationRequest(
          start.attemptId(), start.modelProfileRevisionId(), start.prompt(), principal.accountId()
        ),
        new GenerationCancellation()
      ).toCompletableFuture().orTimeout(requestTimeoutMs, TimeUnit.MILLISECONDS).join();
      if (generation == null) {
        throw new IllegalStateException("Narrative model returned no response");
      }
      proposal = proposalParser.parse(generation.rawOutput());
    } catch (OpeningProposalParser.InvalidNarrativeProposalException exception) {
      return transactions.failOpening(
        principal, start.attemptId(), "INVALID_OUTPUT", "NARRATIVE_PROPOSAL_INVALID",
        "Narrative proposal did not match the turn contract"
      );
    } catch (CompletionException exception) {
      String status = hasCause(exception, TimeoutException.class) ? "TIMED_OUT" : "FAILED";
      String code = hasCause(exception, TimeoutException.class) ? "MODEL_TIMEOUT" : "MODEL_FAILURE";
      return transactions.failOpening(principal, start.attemptId(), status, code, "Narrative model failed");
    } catch (RuntimeException exception) {
      return transactions.failOpening(
        principal, start.attemptId(), "FAILED", "MODEL_FAILURE", "Narrative model failed"
      );
    }
    return transactions.completeIntent(principal, start.attemptId(), proposal, generation, traceId);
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
