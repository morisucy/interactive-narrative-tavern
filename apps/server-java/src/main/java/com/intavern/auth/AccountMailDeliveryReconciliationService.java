package com.intavern.auth;

import com.intavern.auth.persistence.AccountMailDeliveryAdminRecord;
import com.intavern.auth.persistence.AccountMailDeliveryReconciliationCandidate;
import com.intavern.auth.persistence.AccountMailDeliveryReconciliationMapper;
import com.intavern.auth.persistence.AccountMailDeliveryReconciliationRecord;
import com.intavern.auth.persistence.PasswordResetMapper;
import com.intavern.auth.persistence.PasswordResetTokenRecord;
import com.intavern.auth.persistence.VerificationMailDeliveryRecord;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resolves quarantined Mail Delivery outcomes exactly once without reopening
 * the original provider work or exposing its protected payload.
 */
@Service
public class AccountMailDeliveryReconciliationService {

  static final String CONFIRMED_NOT_SENT_CODE = "HUMAN_CONFIRMED_NOT_SENT";

  private final AccountMailDeliveryReconciliationMapper mapper;
  private final AccountVerificationMailService verificationMail;
  private final PasswordResetMapper passwordResetMapper;

  public AccountMailDeliveryReconciliationService(
    AccountMailDeliveryReconciliationMapper mapper,
    AccountVerificationMailService verificationMail,
    PasswordResetMapper passwordResetMapper
  ) {
    this.mapper = mapper;
    this.verificationMail = verificationMail;
    this.passwordResetMapper = passwordResetMapper;
  }

  @Transactional(readOnly = true)
  public List<AccountMailDeliveryAdminRecord> list(String accountId) {
    return mapper.listDeliveries(accountId);
  }

  @Transactional(readOnly = true)
  public List<AccountMailDeliveryAdminRecord> listRequired(int requestedLimit) {
    int limit = Math.max(1, Math.min(requestedLimit, 100));
    return mapper.listReconciliationRequired(limit);
  }

  @Transactional
  public MailDeliveryReconciliationResult reconcile(Command command) {
    AccountMailDeliveryReconciliationRecord existing =
      mapper.findReconciliation(command.deliveryId(), command.accountId()).orElse(null);
    if (existing != null) {
      return replay(existing, command.decision());
    }

    AccountMailDeliveryReconciliationCandidate candidate =
      mapper.findCandidateForUpdate(command.deliveryId(), command.accountId()).orElse(null);
    if (candidate == null) {
      existing = mapper.findReconciliation(command.deliveryId(), command.accountId()).orElse(null);
      if (existing != null) {
        return replay(existing, command.decision());
      }
      if (mapper.findDelivery(command.deliveryId(), command.accountId()).isPresent()) {
        throw new BusinessException(ErrorCode.CONFLICT);
      }
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }

    if (candidate.failureClass() != MailDeliveryFailureClass.INDETERMINATE
      || candidate.lastErrorCode() == null) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }

    Instant resolvedAt = mapper.selectDatabaseNow();
    Resolution resolution = command.decision() == Decision.CONFIRMED_SENT
      ? resolveAsSent(candidate)
      : resolveAsNotSent(candidate, resolvedAt);
    if (mapper.resolveDelivery(
      candidate.deliveryId(),
      resolution.deliveryStatus(),
      resolution.deliveryFailureClass(),
      resolution.deliveryErrorCode(),
      resolution.terminalReasonCode()
    ) != 1) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    if (mapper.resolveJob(
      candidate.deliveryId(),
      resolution.jobStatus(),
      resolution.jobFailureClass(),
      resolution.jobErrorCode()
    ) != 1) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }

    mapper.insertReconciliation(
      candidate.deliveryId(),
      candidate.accountId(),
      candidate.purpose(),
      command.decision().name(),
      command.evidenceSource().name(),
      command.evidenceReference(),
      command.reason(),
      candidate.failureClass().name(),
      candidate.lastErrorCode(),
      resolution.action(),
      resolution.successorDeliveryId(),
      command.operatorAccountId(),
      command.requestId(),
      resolvedAt
    );
    mapper.insertAudit(
      UUID.randomUUID().toString(),
      candidate.accountId(),
      candidate.deliveryId(),
      candidate.purpose(),
      command.decision().name(),
      command.evidenceSource().name(),
      command.evidenceReference(),
      command.reason(),
      candidate.lastErrorCode(),
      resolution.action(),
      resolution.successorDeliveryId(),
      command.operatorAccountId(),
      command.requestId(),
      resolvedAt
    );
    return result(candidate.deliveryId(), candidate.accountId(), false);
  }

  private Resolution resolveAsSent(AccountMailDeliveryReconciliationCandidate candidate) {
    return new Resolution(
      "SENT",
      "COMPLETED",
      null,
      null,
      null,
      null,
      null,
      "DELIVERY_CONFIRMED_SENT",
      null
    );
  }

  private Resolution resolveAsNotSent(
    AccountMailDeliveryReconciliationCandidate candidate,
    Instant resolvedAt
  ) {
    if (MailDeliveryPurpose.EMAIL_VERIFICATION.name().equals(candidate.purpose())) {
      VerificationMailDeliveryRecord successor = verificationMail.replaceAfterConfirmedNotSent(
        candidate.deliveryId(), candidate.accountId()
      );
      return new Resolution(
        "SUPERSEDED",
        "DEAD_LETTER",
        null,
        null,
        CONFIRMED_NOT_SENT_CODE,
        MailDeliveryFailureClass.PERMANENT.name(),
        CONFIRMED_NOT_SENT_CODE,
        "VERIFICATION_REPLACED",
        successor.deliveryId()
      );
    }
    if (!MailDeliveryPurpose.PASSWORD_RESET.name().equals(candidate.purpose())) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }

    PasswordResetTokenRecord token = passwordResetMapper
      .findTokenByIdForUpdate(candidate.tokenReferenceId())
      .orElse(null);
    if (token != null) {
      if (!candidate.accountId().equals(token.accountId()) || token.usedAt() != null) {
        throw new BusinessException(ErrorCode.CONFLICT);
      }
      if (token.invalidatedAt() == null
        && passwordResetMapper.invalidateTokenById(token.id(), resolvedAt) != 1) {
        throw new BusinessException(ErrorCode.CONFLICT);
      }
    }
    return new Resolution(
      "PERMANENT_FAILED",
      "DEAD_LETTER",
      MailDeliveryFailureClass.PERMANENT.name(),
      CONFIRMED_NOT_SENT_CODE,
      CONFIRMED_NOT_SENT_CODE,
      MailDeliveryFailureClass.PERMANENT.name(),
      CONFIRMED_NOT_SENT_CODE,
      "PASSWORD_RESET_REINITIATION_REQUIRED",
      null
    );
  }

  private MailDeliveryReconciliationResult replay(
    AccountMailDeliveryReconciliationRecord existing,
    Decision requestedDecision
  ) {
    if (!existing.decision().equals(requestedDecision.name())) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    return result(existing.deliveryId(), existing.accountId(), true);
  }

  private MailDeliveryReconciliationResult result(String deliveryId, String accountId, boolean replayed) {
    AccountMailDeliveryAdminRecord delivery = mapper.findDelivery(deliveryId, accountId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    AccountMailDeliveryReconciliationRecord reconciliation =
      mapper.findReconciliation(deliveryId, accountId)
        .orElseThrow(() -> new BusinessException(ErrorCode.SYSTEM_INTERNAL_ERROR));
    return new MailDeliveryReconciliationResult(
      delivery,
      reconciliation.decision(),
      reconciliation.resolutionAction(),
      reconciliation.successorDeliveryId(),
      reconciliation.resolvedAt(),
      replayed
    );
  }

  public enum Decision {
    CONFIRMED_SENT,
    CONFIRMED_NOT_SENT
  }

  public enum EvidenceSource {
    PROVIDER_CONSOLE,
    PROVIDER_SUPPORT,
    MAIL_LOG,
    RECIPIENT_CONFIRMATION,
    OTHER
  }

  public record Command(
    String accountId,
    String deliveryId,
    Decision decision,
    EvidenceSource evidenceSource,
    String evidenceReference,
    String reason,
    String operatorAccountId,
    String requestId
  ) {
  }

  public record MailDeliveryReconciliationResult(
    AccountMailDeliveryAdminRecord delivery,
    String decision,
    String resolutionAction,
    String successorDeliveryId,
    Instant resolvedAt,
    boolean replayed
  ) {
  }

  private record Resolution(
    String deliveryStatus,
    String jobStatus,
    String deliveryFailureClass,
    String deliveryErrorCode,
    String terminalReasonCode,
    String jobFailureClass,
    String jobErrorCode,
    String action,
    String successorDeliveryId
  ) {
  }
}
