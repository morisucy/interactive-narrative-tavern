package com.intavern.world;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.generation.GenerationExecutionRegistry;
import com.intavern.world.WorldGovernancePayloads.GovernanceRevisionPayload;
import com.intavern.world.dto.SubmitWorldReviewRequest;
import com.intavern.world.dto.WithdrawWorldReviewRequest;
import com.intavern.world.dto.WorldReviewDecisionRequest;
import com.intavern.world.dto.WorldSafetyActionRequest;
import com.intavern.world.persistence.WorldGovernanceMapper;
import com.intavern.world.persistence.WorldGovernanceRecord;
import com.intavern.world.persistence.WorldReviewRecord;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class WorldGovernanceService {

  private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() { };

  private final WorldGovernanceMapper mapper;
  private final ObjectMapper objectMapper;
  private final Clock clock;
  private final GenerationExecutionRegistry executions;

  public WorldGovernanceService(
    WorldGovernanceMapper mapper,
    ObjectMapper objectMapper,
    Clock clock,
    GenerationExecutionRegistry executions
  ) {
    this.mapper = mapper;
    this.objectMapper = objectMapper;
    this.clock = clock;
    this.executions = executions;
  }

  @Transactional(readOnly = true)
  public List<GovernanceRevisionPayload> list(String reviewStatus, Boolean blocked) {
    String status = reviewStatus == null || reviewStatus.isBlank() ? null : reviewStatus.trim().toUpperCase();
    if (status != null && !List.of("SUBMITTED", "APPROVED", "REJECTED", "WITHDRAWN").contains(status)) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
    return mapper.listGovernance(status, blocked).stream().map(this::payload).toList();
  }

  @Transactional(readOnly = true)
  public GovernanceRevisionPayload detail(String revisionId) {
    return mapper.findGovernance(revisionId).map(this::payload)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
  }

  @Transactional
  public GovernanceRevisionPayload submit(
    String accountId,
    String revisionId,
    SubmitWorldReviewRequest request,
    String requestId
  ) {
    WorldGovernanceRecord revision = locked(revisionId);
    if (!accountId.equals(revision.ownerAccountId()) || "OFFICIAL".equals(revision.visibility())) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }
    if (!"ACTIVE".equals(revision.lifecycle()) || !"PASSED".equals(revision.safetyAssessmentStatus())
      || "BLOCK".equals(revision.safetyAction()) || "SUBMITTED".equals(revision.reviewStatus())
      || "APPROVED".equals(revision.reviewStatus())) {
      throw new BusinessException(ErrorCode.CONFLICT, conflictData(revision));
    }
    Instant now = clock.instant();
    String reviewId = UUID.randomUUID().toString();
    List<String> evidence = evidence(request.evidence());
    mapper.insertReview(
      reviewId, revisionId, mapper.nextReviewAttemptNo(revisionId), accountId, json(evidence), now
    );
    audit(accountId, "WORLD_PUBLICATION_SUBMITTED", revisionId, requestId, Map.of(
      "reviewId", reviewId, "evidence", evidence
    ), now);
    return detail(revisionId);
  }

  @Transactional
  public GovernanceRevisionPayload withdraw(
    String accountId,
    String reviewId,
    WithdrawWorldReviewRequest request,
    String requestId
  ) {
    WorldReviewRecord review = review(reviewId);
    if (!accountId.equals(review.submittedByAccountId())) throw new BusinessException(ErrorCode.FORBIDDEN);
    if (mapper.withdrawReview(reviewId, accountId, request.expectedVersion(), clock.instant()) != 1) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    audit(accountId, "WORLD_PUBLICATION_WITHDRAWN", review.worldRevisionId(), requestId, Map.of(
      "reviewId", reviewId, "expectedVersion", request.expectedVersion()
    ), clock.instant());
    return detail(review.worldRevisionId());
  }

  @Transactional
  public GovernanceRevisionPayload decide(
    String operatorAccountId,
    String reviewId,
    String decision,
    WorldReviewDecisionRequest request,
    String requestId
  ) {
    String status = decision == null ? "" : decision.trim().toUpperCase();
    if (!List.of("APPROVED", "REJECTED").contains(status)) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
    WorldReviewRecord review = review(reviewId);
    WorldGovernanceRecord revision = locked(review.worldRevisionId());
    if (!"SUBMITTED".equals(review.status())) throw new BusinessException(ErrorCode.CONFLICT);
    if ("APPROVED".equals(status) && (!"ACTIVE".equals(revision.lifecycle())
      || !"PASSED".equals(revision.safetyAssessmentStatus()) || "BLOCK".equals(revision.safetyAction()))) {
      throw new BusinessException(ErrorCode.CONFLICT, conflictData(revision));
    }
    List<String> evidence = evidence(request.evidence());
    Instant now = clock.instant();
    if (mapper.updateReviewDecision(
      reviewId, request.expectedVersion(), status, operatorAccountId,
      request.reason().trim(), json(evidence), now
    ) != 1) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    if ("APPROVED".equals(status)) mapper.updateWorldVisibility(revision.worldId(), "PUBLIC", now);
    audit(operatorAccountId, "WORLD_PUBLICATION_" + status, revision.worldRevisionId(), requestId, Map.of(
      "reviewId", reviewId, "reason", request.reason().trim(), "evidence", evidence,
      "expectedVersion", request.expectedVersion()
    ), now);
    return detail(revision.worldRevisionId());
  }

  @Transactional
  public GovernanceRevisionPayload safetyAction(
    String operatorAccountId,
    String revisionId,
    String action,
    WorldSafetyActionRequest request,
    String requestId
  ) {
    String normalized = action == null ? "" : action.trim().toUpperCase();
    if (!List.of("BLOCK", "CLEAR").contains(normalized)) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
    WorldGovernanceRecord revision = locked(revisionId);
    int currentEventNo = revision.safetyEventNo() == null ? 0 : revision.safetyEventNo();
    if (request.expectedEventNo() != currentEventNo || normalized.equals(revision.safetyAction())) {
      throw new BusinessException(ErrorCode.CONFLICT, conflictData(revision));
    }
    List<String> evidence = evidence(request.evidence());
    Instant now = clock.instant();
    int nextEventNo = mapper.nextSafetyEventNo(revisionId);
    mapper.insertSafetyEvent(
      UUID.randomUUID().toString(), revisionId, nextEventNo, normalized,
      request.reasonCode(), request.reason().trim(), json(evidence), operatorAccountId, requestId, now
    );
    if ("BLOCK".equals(normalized)) {
      List<String> activeAttemptIds = mapper.findActiveAttemptIdsForRevision(revisionId);
      mapper.failActiveAttemptsForRevision(revisionId, now);
      mapper.releaseReservationsForRevision(revisionId, now);
      mapper.completeJobsForRevision(revisionId, now);
      mapper.failProviderRequestsForRevision(revisionId, now);
      cancelAfterCommit(activeAttemptIds);
    }
    audit(operatorAccountId, "WORLD_SAFETY_" + normalized, revisionId, requestId, Map.of(
      "eventNo", nextEventNo, "reasonCode", request.reasonCode(),
      "reason", request.reason().trim(), "evidence", evidence
    ), now);
    return detail(revisionId);
  }

  private WorldGovernanceRecord locked(String revisionId) {
    mapper.lockRevision(revisionId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    // A second statement gets a fresh READ COMMITTED snapshot after a concurrent lock wait.
    return mapper.findGovernance(revisionId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
  }

  private void cancelAfterCommit(List<String> attemptIds) {
    Runnable cancel = () -> attemptIds.forEach(executions::requestCancellation);
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
      cancel.run();
      return;
    }
    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
      @Override
      public void afterCommit() {
        cancel.run();
      }
    });
  }

  private WorldReviewRecord review(String reviewId) {
    return mapper.findReviewForUpdate(reviewId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
  }

  private void audit(
    String operator,
    String action,
    String revisionId,
    String requestId,
    Object details,
    Instant now
  ) {
    mapper.insertAudit(UUID.randomUUID().toString(), operator, action, revisionId, requestId, json(details), now);
  }

  private Map<String, Object> conflictData(WorldGovernanceRecord revision) {
    return Map.of(
      "worldRevisionId", revision.worldRevisionId(),
      "lifecycle", revision.lifecycle(),
      "safetyAssessmentStatus", revision.safetyAssessmentStatus(),
      "reviewStatus", revision.reviewStatus() == null ? "NONE" : revision.reviewStatus(),
      "safetyAction", revision.safetyAction() == null ? "CLEAR" : revision.safetyAction()
    );
  }

  private List<String> evidence(List<String> values) {
    if (values == null) return List.of();
    return values.stream().map(String::trim).filter(value -> !value.isEmpty()).distinct().toList();
  }

  private GovernanceRevisionPayload payload(WorldGovernanceRecord row) {
    try {
      return new GovernanceRevisionPayload(
        row.worldId(), row.worldRevisionId(), row.worldCode(), row.worldName(), row.ownerAccountId(),
        row.visibility(), row.revisionNo(), row.lifecycle(), row.safetyAssessmentStatus(),
        row.reviewId(), row.reviewAttemptNo(), row.reviewStatus(), row.reviewVersion(), row.decisionReason(),
        readList(row.reviewEvidenceJson()), row.safetyAction(), row.safetyEventNo(), row.safetyReasonCode(),
        row.safetyReason(), readList(row.safetyEvidenceJson()), "BLOCK".equals(row.safetyAction()), row.previousRevisionId(),
        row.previousManifestJson() == null ? null : objectMapper.readTree(row.previousManifestJson()),
        objectMapper.readTree(row.manifestJson()),
        row.createdAt(), row.updatedAt()
      );
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException("Persisted World governance data is invalid", exception);
    }
  }

  private List<String> readList(String json) throws JsonProcessingException {
    return objectMapper.readValue(json == null ? "[]" : json, STRING_LIST);
  }

  private String json(Object value) {
    try {
      return objectMapper.writeValueAsString(value);
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException("Unable to serialize World governance data", exception);
    }
  }
}
