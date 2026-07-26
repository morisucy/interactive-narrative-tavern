package com.intavern.auth;

import com.intavern.auth.MailPayloadProtector.Binding;
import com.intavern.auth.MailPayloadProtector.ProtectedPayload;
import com.intavern.auth.MailPayloadProtector.RecoveredPayload;
import com.intavern.auth.persistence.AccountMailDeliveryJobInsert;
import com.intavern.auth.persistence.AccountMailDeliveryJobMapper;
import com.intavern.auth.persistence.AccountMailDeliveryJobRow;
import com.intavern.auth.persistence.AccountMailDeliveryJobSummaryRow;
import com.intavern.auth.persistence.AccountMailDeliveryPayloadInsert;
import com.intavern.auth.persistence.AccountMailDeliveryWorkRow;
import com.intavern.config.MailJobRunnerProperties;
import com.intavern.security.TokenService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.intavern.common.persistence.DatabaseTime.atMillisecondPrecision;

/** Owns every fenced database transition for persisted Account Mail Delivery work. */
@Service
public class AccountMailDeliveryJobService implements AccountMailDeliveryQueue {

  static final String OUTCOME_UNKNOWN = "MAIL_DELIVERY_OUTCOME_UNKNOWN";

  private final AccountMailDeliveryJobMapper mapper;
  private final MailPayloadProtector payloadProtector;
  private final TokenService tokenService;
  private final MailJobRunnerProperties properties;
  private final Clock clock;

  public AccountMailDeliveryJobService(
    AccountMailDeliveryJobMapper mapper,
    MailPayloadProtector payloadProtector,
    TokenService tokenService,
    MailJobRunnerProperties properties,
    Clock clock
  ) {
    this.mapper = mapper;
    this.payloadProtector = payloadProtector;
    this.tokenService = tokenService;
    this.properties = properties;
    this.clock = clock;
  }

  @Override
  @Transactional
  public void enqueue(AccountMailDeliveryCommand command) {
    Objects.requireNonNull(command, "command");
    Instant now = atMillisecondPrecision(clock.instant());
    Instant expiresAt = atMillisecondPrecision(command.expiresAt());
    if (!expiresAt.isAfter(now)) {
      throw new IllegalArgumentException("Account Mail Delivery token must be unexpired when queued");
    }
    Binding binding = binding(command, expiresAt);
    ProtectedPayload payload = payloadProtector.protect(
      binding,
      command.recipient(),
      command.rawToken(),
      expiresAt
    );
    mapper.insertPayload(new AccountMailDeliveryPayloadInsert(
      command.deliveryId(),
      payload.formatVersion(),
      payload.keyId(),
      payload.nonce(),
      payload.ciphertext(),
      payload.recoverableUntil(),
      now
    ));
    mapper.insertJob(new AccountMailDeliveryJobInsert(command.deliveryId()));
  }

  @Transactional
  public AccountMailDeliveryJobClaim claimNext(String leaseOwner) {
    return claim(mapper.findNextClaimable().orElse(null), leaseOwner);
  }

  @Transactional
  public AccountMailDeliveryJobClaim claimDelivery(
    String deliveryId,
    String leaseOwner
  ) {
    return claim(mapper.findClaimableById(deliveryId).orElse(null), leaseOwner);
  }

  @Transactional
  public PreparedDelivery prepareProviderCall(AccountMailDeliveryJobClaim claim, Instant now) {
    now = atMillisecondPrecision(now);
    AccountMailDeliveryWorkRow work = mapper.findWorkForLease(
      claim.deliveryId(), claim.leaseOwner(), claim.fenceToken()
    ).orElseThrow(() -> new AccountMailDeliveryLeaseLostException(claim.deliveryId()));
    if (work.formatVersion() == null
      || work.keyId() == null
      || work.nonce() == null
      || work.ciphertext() == null
      || work.recoverableUntil() == null) {
      throw new MailDeliveryWorkUnavailableException(
        work.deliveryId(), MailDeliveryWorkUnavailableReason.PAYLOAD_UNAVAILABLE
      );
    }
    assertRecoverable(work, now);
    Binding binding = new Binding(
      work.deliveryId(),
      work.accountId(),
      work.purpose(),
      work.tokenReferenceId(),
      work.expiresAt()
    );
    RecoveredPayload recovered = payloadProtector.recover(binding, new ProtectedPayload(
      work.formatVersion(),
      work.keyId(),
      work.nonce(),
      work.ciphertext(),
      work.recoverableUntil()
    ));
    if (!sameHash(work.tokenHash(), tokenService.sha256Hex(recovered.rawToken()))) {
      throw new MailDeliveryWorkUnavailableException(
        work.deliveryId(), MailDeliveryWorkUnavailableReason.TOKEN_MISMATCH
      );
    }
    if (mapper.markProviderStarted(
      claim.deliveryId(), claim.leaseOwner(), claim.fenceToken()
    ) != 1) {
      throw new AccountMailDeliveryLeaseLostException(claim.deliveryId());
    }
    return new PreparedDelivery(
      new AccountMailDeliveryCommand(
        work.deliveryId(),
        work.accountId(),
        work.purpose(),
        work.tokenReferenceId(),
        recovered.recipient(),
        recovered.rawToken(),
        work.expiresAt()
      ),
      work.attemptCount() + 1
    );
  }

  @Transactional
  public void renew(AccountMailDeliveryJobClaim claim) {
    if (mapper.renewLease(
      claim.deliveryId(), claim.leaseOwner(), claim.fenceToken(), properties.leaseDurationMs()
    ) != 1) {
      throw new AccountMailDeliveryLeaseLostException(claim.deliveryId());
    }
  }

  @Transactional
  public void retryOrDeadLetterBeforeExpiry(
    AccountMailDeliveryJobClaim claim,
    long retryDelayMs,
    Instant expiresAt,
    String errorCode,
    String terminalReasonCode
  ) {
    if (retryDelayMs < 0) {
      throw new IllegalArgumentException("Mail Job retry delay cannot be negative");
    }
    Objects.requireNonNull(expiresAt, "expiresAt");
    errorCode = MailDeliveryFailure.requireStableErrorCode(errorCode);
    terminalReasonCode = MailDeliveryFailure.requireStableErrorCode(terminalReasonCode);
    if (mapper.scheduleRetry(
      claim.deliveryId(), claim.leaseOwner(), claim.fenceToken(), retryDelayMs,
      expiresAt.toEpochMilli(), MailDeliveryFailureClass.TRANSIENT.name(), errorCode
    ) == 1) {
      return;
    }
    deadLetter(
      claim,
      MailDeliveryFailureClass.TRANSIENT,
      errorCode,
      terminalReasonCode
    );
  }

  @Transactional
  public void markSent(AccountMailDeliveryJobClaim claim) {
    finish(
      claim, "SENT", null, null, null,
      "COMPLETED", null, null
    );
  }

  @Transactional
  public void deadLetter(
    AccountMailDeliveryJobClaim claim,
    MailDeliveryFailureClass failureClass,
    String errorCode,
    String terminalReasonCode
  ) {
    if (failureClass == MailDeliveryFailureClass.INDETERMINATE) {
      throw new IllegalArgumentException("Indeterminate delivery requires reconciliation");
    }
    errorCode = MailDeliveryFailure.requireStableErrorCode(errorCode);
    terminalReasonCode = MailDeliveryFailure.requireStableErrorCode(terminalReasonCode);
    String deliveryStatus = failureClass == MailDeliveryFailureClass.TRANSIENT
      ? "RETRYABLE_FAILED"
      : "PERMANENT_FAILED";
    finish(
      claim, deliveryStatus, failureClass.name(), errorCode, terminalReasonCode,
      "DEAD_LETTER", failureClass.name(), errorCode
    );
  }

  @Transactional
  public void requireReconciliation(
    AccountMailDeliveryJobClaim claim,
    String errorCode
  ) {
    errorCode = MailDeliveryFailure.requireStableErrorCode(errorCode);
    finish(
      claim,
      "DELIVERY_INDETERMINATE",
      MailDeliveryFailureClass.INDETERMINATE.name(),
      errorCode,
      errorCode,
      "RECONCILIATION_REQUIRED",
      MailDeliveryFailureClass.INDETERMINATE.name(),
      errorCode
    );
  }

  @Transactional
  public void closeUnavailableVerification(
    AccountMailDeliveryJobClaim claim,
    boolean replaced,
    String terminalReasonCode
  ) {
    terminalReasonCode = MailDeliveryFailure.requireStableErrorCode(terminalReasonCode);
    finish(
      claim,
      replaced ? "SUPERSEDED" : "EXPIRED",
      null,
      null,
      terminalReasonCode,
      "DEAD_LETTER",
      MailDeliveryFailureClass.PERMANENT.name(),
      terminalReasonCode
    );
  }

  @Transactional
  public boolean quarantineOneExpiredProviderCall() {
    List<AccountMailDeliveryJobRow> expired = mapper.findExpiredStarted(1);
    if (expired.isEmpty()) {
      return false;
    }
    AccountMailDeliveryJobRow job = expired.getFirst();
    if (mapper.quarantineExpiredStarted(
      job.deliveryId(), job.leaseOwner(), job.fenceToken(), OUTCOME_UNKNOWN
    ) != 1) {
      throw new AccountMailDeliveryLeaseLostException(job.deliveryId());
    }
    return true;
  }

  @Transactional(readOnly = true)
  public AccountMailDeliveryJobRow findJob(String deliveryId) {
    return mapper.findJobByDeliveryId(deliveryId).orElse(null);
  }

  @Transactional(readOnly = true)
  public AccountMailDeliveryJobSummaryRow summarize() {
    return mapper.summarizeJobs();
  }

  private AccountMailDeliveryJobClaim claim(
    AccountMailDeliveryJobRow job,
    String leaseOwner
  ) {
    if (job == null) {
      return null;
    }
    if (mapper.claim(
      job.jobId(), job.fenceToken(), leaseOwner, properties.leaseDurationMs()
    ) != 1) {
      return null;
    }
    return new AccountMailDeliveryJobClaim(
      job.deliveryId(), leaseOwner, job.fenceToken() + 1, job.claimCount() + 1
    );
  }

  private void finish(
    AccountMailDeliveryJobClaim claim,
    String deliveryStatus,
    String deliveryFailureClass,
    String deliveryErrorCode,
    String terminalReasonCode,
    String jobStatus,
    String jobFailureClass,
    String jobErrorCode
  ) {
    mapper.deletePayload(claim.deliveryId(), claim.leaseOwner(), claim.fenceToken());
    if (mapper.transitionDeliveryTerminal(
      claim.deliveryId(), claim.leaseOwner(), claim.fenceToken(), deliveryStatus,
      deliveryFailureClass, deliveryErrorCode, terminalReasonCode
    ) != 1) {
      throw new AccountMailDeliveryLeaseLostException(claim.deliveryId());
    }
    if (mapper.transitionJobTerminal(
      claim.deliveryId(), claim.leaseOwner(), claim.fenceToken(), jobStatus,
      jobFailureClass, jobErrorCode
    ) != 1) {
      throw new AccountMailDeliveryLeaseLostException(claim.deliveryId());
    }
  }

  private void assertRecoverable(AccountMailDeliveryWorkRow work, Instant now) {
    if (!"PENDING".equals(work.deliveryStatus())) {
      throw new AccountMailDeliveryLeaseLostException(work.deliveryId());
    }
    if (work.tokenHash() == null
      || work.tokenUsedAt() != null
      || work.tokenInvalidatedAt() != null) {
      throw new MailDeliveryWorkUnavailableException(
        work.deliveryId(), MailDeliveryWorkUnavailableReason.TOKEN_UNAVAILABLE
      );
    }
    if (!work.tokenExpiresAt().isAfter(now)
      || !work.expiresAt().isAfter(now)
      || !work.recoverableUntil().isAfter(now)) {
      throw new MailDeliveryWorkUnavailableException(
        work.deliveryId(), MailDeliveryWorkUnavailableReason.TOKEN_EXPIRED
      );
    }
  }

  private static boolean sameHash(String expected, String actual) {
    return MessageDigest.isEqual(
      expected.getBytes(StandardCharsets.US_ASCII),
      actual.getBytes(StandardCharsets.US_ASCII)
    );
  }

  private static Binding binding(AccountMailDeliveryCommand command, Instant expiresAt) {
    return new Binding(
      command.deliveryId(),
      command.accountId(),
      command.purpose(),
      command.tokenReferenceId(),
      expiresAt
    );
  }

  public record PreparedDelivery(AccountMailDeliveryCommand command, int attemptCount) {
  }

  public enum MailDeliveryWorkUnavailableReason {
    TOKEN_UNAVAILABLE,
    TOKEN_EXPIRED,
    TOKEN_MISMATCH,
    PAYLOAD_UNAVAILABLE
  }

  public static final class MailDeliveryWorkUnavailableException extends RuntimeException {
    private final MailDeliveryWorkUnavailableReason reason;

    MailDeliveryWorkUnavailableException(
      String deliveryId,
      MailDeliveryWorkUnavailableReason reason
    ) {
      super("Account Mail Delivery work is unavailable for Delivery " + deliveryId);
      this.reason = reason;
    }

    public MailDeliveryWorkUnavailableReason reason() {
      return reason;
    }
  }
}
