package com.intavern.adventure;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.intavern.adventure.persistence.AdventureMapper;
import com.intavern.adventure.persistence.GenerationAttemptRow;
import com.intavern.adventure.persistence.GenerationJobRow;
import com.intavern.adventure.persistence.ProviderRequestContext;
import com.intavern.adventure.persistence.ProviderRequestRow;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.generation.GenerationPolicyRules;
import com.intavern.generation.NarrativeModelClient.GenerationResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GenerationTransactionService {

  private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {
  };

  private final AdventureMapper mapper;
  private final ObjectMapper objectMapper;
  private final Clock clock;

  public GenerationTransactionService(
    AdventureMapper mapper,
    ObjectMapper objectMapper,
    Clock clock
  ) {
    this.mapper = mapper;
    this.objectMapper = objectMapper;
    this.clock = clock;
  }

  @Transactional
  public void failAttempt(
    String accountId,
    String attemptId,
    GenerationAttemptStatus status,
    String failureCode,
    String failureMessage,
    String leaseOwner
  ) {
    GenerationAttemptRow attempt = mapper.findAttemptForUpdate(accountId, attemptId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    if (GenerationAttemptStatus.fromPersistence(attempt.status()) == GenerationAttemptStatus.STARTED) {
      assertValidLease(attemptId, leaseOwner);
      Instant now = clock.instant();
      mapper.markAttemptFailed(attemptId, status.name(), failureCode, failureMessage, now);
      mapper.releaseReservation(attemptId, now);
    }
  }

  @Transactional
  public GenerationCancellationResult cancelByCommand(
    String accountId,
    String adventureId,
    String commandId
  ) {
    GenerationAttemptRow attempt = mapper.findAttemptByCommandForUpdate(
      accountId, adventureId, commandId
    ).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    return cancelLockedAttempt(attempt);
  }

  /** Cancels through the same persisted state machine without requiring Player ownership. */
  @Transactional
  public GenerationCancellationResult cancelByCommandForSupport(String adventureId, String commandId) {
    GenerationAttemptRow attempt = mapper.findAttemptByCommandForSupportForUpdate(adventureId, commandId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    return cancelLockedAttempt(attempt);
  }

  private GenerationCancellationResult cancelLockedAttempt(GenerationAttemptRow attempt) {
    boolean cancelled = GenerationAttemptStatus.fromPersistence(attempt.status())
      == GenerationAttemptStatus.STARTED;
    if (cancelled) {
      Instant now = clock.instant();
      mapper.markAttemptCancelled(attempt.attemptId(), now);
      mapper.cancelProviderRequests(attempt.attemptId(), now);
      mapper.releaseReservation(attempt.attemptId(), now);
      mapper.markCancelledGenerationJobCompleted(attempt.attemptId(), now);
    }
    return new GenerationCancellationResult(attempt.attemptId(), cancelled);
  }

  @Transactional
  public ProviderRequestStart recordProviderRequest(
    String accountId,
    String attemptId,
    String leaseOwner
  ) {
    assertValidLease(attemptId, leaseOwner);
    GenerationPolicyRules rules = generationPolicyRules(attemptId);
    if (mapper.incrementProviderRequestCount(
      accountId, attemptId, rules.maxProviderRequests(), clock.instant()
    ) != 1) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    ProviderRequestContext context = mapper.findProviderRequestContext(accountId, attemptId);
    List<String> routes = read(context.providerRouteCodesJson(), STRING_LIST);
    if (routes.isEmpty()) {
      throw new IllegalStateException("Pinned Model Profile Revision has no provider route");
    }
    String ephemeralRevisionId = context.ephemeralModelProfileRevisionId();
    String route = ephemeralRevisionId == null
      ? routes.get(Math.min(context.requestNo() - 1, routes.size() - 1))
      : "test-ephemeral";
    mapper.insertProviderRequest(
      attemptId, context.requestNo(), context.modelProfileRevisionId(), ephemeralRevisionId,
      route, clock.instant()
    );
    return new ProviderRequestStart(context.requestNo(), route);
  }

  @Transactional(readOnly = true)
  public ProviderRequestRow latestProviderRequest(String attemptId) {
    return mapper.findLatestProviderRequest(attemptId).orElse(null);
  }

  @Transactional
  public boolean startProviderRequest(
    String accountId,
    String attemptId,
    int requestNo,
    String leaseOwner
  ) {
    GenerationAttemptRow attempt = mapper.findAttemptForUpdate(accountId, attemptId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    if (GenerationAttemptStatus.fromPersistence(attempt.status()) != GenerationAttemptStatus.STARTED) {
      return false;
    }
    assertValidLease(attemptId, leaseOwner);
    return mapper.markProviderRequestStarted(attemptId, requestNo, clock.instant()) == 1;
  }

  @Transactional
  public boolean abandonUncertainProviderRequest(
    String accountId,
    String attemptId,
    int requestNo,
    String leaseOwner
  ) {
    mapper.findAttemptForUpdate(accountId, attemptId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    assertValidLease(attemptId, leaseOwner);
    return mapper.abandonProviderRequest(
      attemptId, requestNo, "RECOVERY_UNCERTAIN_PROVIDER", clock.instant()
    ) == 1;
  }

  @Transactional(readOnly = true)
  public GenerationAttemptRow generationWork(String attemptId) {
    return mapper.findAttemptSystem(attemptId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
  }

  /** Reads the immutable policy pinned to an Attempt before any provider retry is planned. */
  public GenerationPolicyRules generationPolicyRules(String attemptId) {
    String rulesJson = mapper.findGenerationPolicyRulesForAttempt(attemptId);
    if (rulesJson == null) {
      throw new IllegalStateException("Generation Attempt has no pinned Generation Policy");
    }
    try {
      GenerationPolicyRules rules = objectMapper.readValue(rulesJson, GenerationPolicyRules.class);
      if (rules == null
        || rules.maxProviderRequests() == null
        || rules.requiresStructuredOutput() == null
        || rules.maxProviderRequests() < 1
        || rules.maxProviderRequests() > 2
        || !rules.requiresStructuredOutput()) {
        throw new IllegalStateException("Pinned Generation Policy rules are invalid");
      }
      return rules;
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException("Pinned Generation Policy rules are invalid", exception);
    }
  }

  @Transactional
  public GenerationJobClaim claimGenerationJob(
    String attemptId,
    String leaseOwner,
    Instant now,
    Instant leaseExpiresAt
  ) {
    GenerationJobRow job = mapper.findClaimableJobForAttempt(attemptId, now).orElse(null);
    return claim(job, leaseOwner, now, leaseExpiresAt);
  }

  @Transactional
  public GenerationJobClaim claimNextGenerationJob(
    String leaseOwner,
    Instant readyBefore,
    Instant now,
    Instant leaseExpiresAt
  ) {
    GenerationJobRow job = mapper.findNextClaimableJob(readyBefore, now).orElse(null);
    return claim(job, leaseOwner, now, leaseExpiresAt);
  }

  @Transactional
  public void completeGenerationJob(String attemptId, String leaseOwner) {
    mapper.markGenerationJobCompleted(attemptId, leaseOwner, clock.instant());
  }

  @Transactional
  public void recordGenerationJobError(String attemptId, String leaseOwner, String errorCode) {
    assertValidLease(attemptId, leaseOwner);
    mapper.recordGenerationJobError(attemptId, leaseOwner, errorCode, clock.instant());
  }

  @Transactional
  public void recordProviderResponse(
    String accountId,
    String attemptId,
    int requestNo,
    GenerationResponse response,
    String leaseOwner
  ) {
    mapper.findAttemptForUpdate(accountId, attemptId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    assertValidLease(attemptId, leaseOwner);
    mapper.markProviderRequestReceived(
      attemptId, requestNo, response.rawOutput(), response.providerModel(),
      response.promptTokens(), response.completionTokens(), clock.instant()
    );
  }

  @Transactional
  public void recordProviderFailure(
    String accountId,
    String attemptId,
    int requestNo,
    ProviderRequestStatus status,
    String failureCode,
    String leaseOwner
  ) {
    mapper.findAttemptForUpdate(accountId, attemptId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    assertValidLease(attemptId, leaseOwner);
    mapper.markProviderRequestFailed(
      attemptId, requestNo, status.name(), failureCode, clock.instant()
    );
  }

  private GenerationJobClaim claim(
    GenerationJobRow job,
    String leaseOwner,
    Instant now,
    Instant leaseExpiresAt
  ) {
    if (job == null) {
      return null;
    }
    if (mapper.markGenerationJobClaimed(job.jobId(), leaseOwner, leaseExpiresAt, now) != 1) {
      return null;
    }
    return new GenerationJobClaim(job.jobId(), job.attemptId(), leaseOwner, job.deliveryCount() + 1);
  }

  public void assertValidLease(String attemptId, String leaseOwner) {
    if (mapper.lockValidGenerationJobLease(attemptId, leaseOwner, clock.instant()).isEmpty()) {
      throw new GenerationLeaseLostException(attemptId);
    }
  }

  private <T> T read(String value, TypeReference<T> type) {
    try {
      return objectMapper.readValue(value, type);
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException("Persisted Generation configuration is invalid", exception);
    }
  }

  public record GenerationCancellationResult(String attemptId, boolean cancelled) {
  }

}
