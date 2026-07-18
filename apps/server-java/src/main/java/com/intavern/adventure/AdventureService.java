package com.intavern.adventure;

import com.intavern.adventure.AdventurePayloads.AdventurePayload;
import com.intavern.adventure.AdventurePayloads.AdventureOptionPayload;
import com.intavern.adventure.AdventurePayloads.GenerationAttemptPayload;
import com.intavern.adventure.AdventureTransactionService.OpeningStart;
import com.intavern.adventure.AdventureTransactionService.IntentStart;
import com.intavern.adventure.dto.CreateAdventureRequest;
import com.intavern.adventure.dto.CreateLegacySuccessorRequest;
import com.intavern.adventure.dto.ChangeModelProfileRequest;
import com.intavern.adventure.dto.StartOpeningRequest;
import com.intavern.adventure.dto.SubmitIntentRequest;
import com.intavern.generation.GenerationExecutionRegistry;
import com.intavern.security.AuthenticatedPrincipal;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class AdventureService {

  private final AdventureTransactionService transactions;
  private final GenerationTransactionService generationTransactions;
  private final AdventureGenerationJobRunner jobs;
  private final GenerationExecutionRegistry executions;

  public AdventureService(
    AdventureTransactionService transactions,
    GenerationTransactionService generationTransactions,
    AdventureGenerationJobRunner jobs,
    GenerationExecutionRegistry executions
  ) {
    this.transactions = transactions;
    this.generationTransactions = generationTransactions;
    this.jobs = jobs;
    this.executions = executions;
  }

  public AdventurePayload createDraft(AuthenticatedPrincipal principal, CreateAdventureRequest request) {
    return transactions.createDraft(principal, request);
  }

  public AdventurePayload createLegacySuccessor(
    AuthenticatedPrincipal principal,
    String predecessorAdventureId,
    CreateLegacySuccessorRequest request
  ) {
    return transactions.createLegacySuccessor(principal, predecessorAdventureId, request);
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

  public AdventurePayload changeModelProfile(
    AuthenticatedPrincipal principal,
    String adventureId,
    ChangeModelProfileRequest request
  ) {
    return transactions.changeModelProfile(principal, adventureId, request);
  }

  public GenerationAttemptPayload startOpening(
    AuthenticatedPrincipal principal,
    String adventureId,
    StartOpeningRequest request,
    String traceId
  ) {
    OpeningStart start = transactions.startOpening(principal, adventureId, request, traceId);
    if (!start.shouldGenerate()) {
      return transactions.attemptResult(principal.accountId(), start.attemptId());
    }
    return jobs.runNow(principal.accountId(), start.attemptId());
  }

  public GenerationAttemptPayload submitIntent(
    AuthenticatedPrincipal principal,
    String adventureId,
    SubmitIntentRequest request,
    String traceId
  ) {
    IntentStart start = transactions.startIntent(principal, adventureId, request, traceId);
    if (!start.shouldGenerate()) {
      return transactions.attemptResult(principal.accountId(), start.attemptId());
    }
    return jobs.runNow(principal.accountId(), start.attemptId());
  }

  public GenerationAttemptPayload attemptByCommand(
    AuthenticatedPrincipal principal,
    String adventureId,
    String commandId
  ) {
    return transactions.attemptByCommand(principal.accountId(), adventureId, commandId);
  }

  public GenerationAttemptPayload activeAttempt(
    AuthenticatedPrincipal principal,
    String adventureId
  ) {
    return transactions.activeAttempt(principal.accountId(), adventureId);
  }

  public GenerationAttemptPayload cancelByCommand(
    AuthenticatedPrincipal principal,
    String adventureId,
    String commandId
  ) {
    GenerationTransactionService.GenerationCancellationResult cancellation =
      generationTransactions.cancelByCommand(
      principal.accountId(), adventureId, commandId
    );
    if (cancellation.cancelled()) {
      executions.requestCancellation(cancellation.attemptId());
    }
    return transactions.attemptByCommand(principal.accountId(), adventureId, commandId);
  }

}
