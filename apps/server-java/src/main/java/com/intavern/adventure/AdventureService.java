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
    return generate(
      principal,
      start.attemptId(),
      start.modelProfileRevisionId(),
      start.prompt(),
      traceId,
      "opening",
      transactions::completeOpening
    );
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
    return generate(
      principal,
      start.attemptId(),
      start.modelProfileRevisionId(),
      start.prompt(),
      traceId,
      "turn",
      transactions::completeIntent
    );
  }

  private OpeningAttemptPayload generate(
    AuthenticatedPrincipal principal,
    String attemptId,
    String modelProfileRevisionId,
    String prompt,
    String traceId,
    String kind,
    ProposalCommit commit
  ) {
    NarrativeModelClient modelClient = modelClients.getIfAvailable();
    if (modelClient == null) {
      return transactions.failOpening(
        principal, attemptId, "FAILED", "MODEL_UNAVAILABLE", "No narrative model route is available"
      );
    }
    for (int requestNo = 1; requestNo <= 2; requestNo++) {
      NarrativeModelClient.GenerationResponse generation;
      OpeningProposalParser.OpeningProposal proposal;
      try {
        transactions.recordProviderRequest(principal.accountId(), attemptId);
        generation = modelClient.generate(
          new NarrativeModelClient.GenerationRequest(
            attemptId, modelProfileRevisionId, prompt, principal.accountId()
          ),
          new GenerationCancellation()
        ).toCompletableFuture().orTimeout(requestTimeoutMs, TimeUnit.MILLISECONDS).join();
        if (generation == null) {
          throw new IllegalStateException("Narrative model returned no response");
        }
        proposal = proposalParser.parse(generation.rawOutput());
      } catch (OpeningProposalParser.InvalidNarrativeProposalException exception) {
        if (requestNo < 2) {
          continue;
        }
        return invalidProposal(principal, attemptId, kind);
      } catch (CompletionException exception) {
        String status = hasCause(exception, TimeoutException.class) ? "TIMED_OUT" : "FAILED";
        String code = hasCause(exception, TimeoutException.class) ? "MODEL_TIMEOUT" : "MODEL_FAILURE";
        return transactions.failOpening(principal, attemptId, status, code, "Narrative model failed");
      } catch (RuntimeException exception) {
        return transactions.failOpening(
          principal, attemptId, "FAILED", "MODEL_FAILURE", "Narrative model failed"
        );
      }
      try {
        return commit.complete(principal, attemptId, proposal, generation, traceId);
      } catch (AdventureRules.InvalidRuleInputException exception) {
        if (requestNo == 2) {
          return invalidProposal(principal, attemptId, kind);
        }
      }
    }
    throw new IllegalStateException("Narrative proposal retry loop did not resolve");
  }

  private OpeningAttemptPayload invalidProposal(
    AuthenticatedPrincipal principal,
    String attemptId,
    String kind
  ) {
    return transactions.failOpening(
      principal,
      attemptId,
      "INVALID_OUTPUT",
      "NARRATIVE_PROPOSAL_INVALID",
      "Narrative proposal did not satisfy the pinned " + kind + " rules"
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

  @FunctionalInterface
  private interface ProposalCommit {
    OpeningAttemptPayload complete(
      AuthenticatedPrincipal principal,
      String attemptId,
      OpeningProposalParser.OpeningProposal proposal,
      NarrativeModelClient.GenerationResponse generation,
      String traceId
    );
  }
}
