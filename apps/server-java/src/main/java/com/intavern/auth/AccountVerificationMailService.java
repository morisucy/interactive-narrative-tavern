package com.intavern.auth;

import com.intavern.auth.persistence.AccountVerificationTokenInsert;
import com.intavern.auth.persistence.AuthAccountRecord;
import com.intavern.auth.persistence.AuthMapper;
import com.intavern.auth.persistence.VerificationMailDeliveryInsert;
import com.intavern.auth.persistence.VerificationMailDeliveryRecord;
import com.intavern.auth.persistence.VerificationMailReplacementCandidate;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.config.EmailVerificationProperties;
import com.intavern.security.TokenService;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.intavern.common.persistence.DatabaseTime.atMillisecondPrecision;

@Service
public class AccountVerificationMailService {

  private final AuthMapper authMapper;
  private final TokenService tokenService;
  private final Clock clock;
  private final long tokenTtlSeconds;
  private final long resendCooldownSeconds;
  private final AccountMailDeliveryQueue deliveryQueue;
  private final AccountMailDeliveryJobService deliveryJobs;

  @Autowired
  public AccountVerificationMailService(
    AuthMapper authMapper,
    TokenService tokenService,
    Clock clock,
    EmailVerificationProperties properties,
    AccountMailDeliveryJobService deliveryJobs
  ) {
    this(
      authMapper,
      tokenService,
      clock,
      properties.tokenTtlSeconds(),
      properties.resendCooldownSeconds(),
      deliveryJobs,
      deliveryJobs
    );
  }

  AccountVerificationMailService(
    AuthMapper authMapper,
    TokenService tokenService,
    Clock clock,
    long tokenTtlSeconds,
    long resendCooldownSeconds,
    AccountMailDeliveryQueue deliveryQueue
  ) {
    this(
      authMapper,
      tokenService,
      clock,
      tokenTtlSeconds,
      resendCooldownSeconds,
      deliveryQueue,
      null
    );
  }

  private AccountVerificationMailService(
    AuthMapper authMapper,
    TokenService tokenService,
    Clock clock,
    long tokenTtlSeconds,
    long resendCooldownSeconds,
    AccountMailDeliveryQueue deliveryQueue,
    AccountMailDeliveryJobService deliveryJobs
  ) {
    this.authMapper = authMapper;
    this.tokenService = tokenService;
    this.clock = clock;
    this.tokenTtlSeconds = tokenTtlSeconds;
    this.resendCooldownSeconds = resendCooldownSeconds;
    this.deliveryQueue = deliveryQueue;
    this.deliveryJobs = deliveryJobs;
  }

  void queueInitial(String accountId, String email, Instant createdAt) {
    queue(accountId, email, createdAt);
  }

  @Transactional
  public VerificationMailDeliveryRecord resend(String accountId) {
    // Verification locks a token before its Account. Lock every live token first
    // so resend follows the same order and cannot deadlock with activation.
    authMapper.lockUnusedVerificationTokens(accountId);
    AuthAccountRecord account = authMapper.findAccountByIdForUpdate(accountId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    if (!"PENDING_VERIFICATION".equals(account.status())) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    if (authMapper.hasVerificationReconciliationRequired(accountId)) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }

    Instant now = atMillisecondPrecision(clock.instant());
    authMapper.findLatestVerificationMailDelivery(accountId).ifPresent(latest -> {
      if (latest.createdAt().plusSeconds(resendCooldownSeconds).isAfter(now)) {
        throw new BusinessException(ErrorCode.RATE_LIMITED);
      }
    });
    authMapper.invalidateUnusedVerificationTokens(accountId, now);
    return queue(accountId, account.email(), now);
  }

  public List<VerificationMailDeliveryRecord> list(String accountId) {
    if (authMapper.findAccountById(accountId).isEmpty()) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
    return authMapper.listVerificationMailDeliveries(accountId);
  }

  /**
   * Ensures a fresh verification Delivery exists after a human has established
   * that the quarantined Delivery was not sent. This path intentionally does
   * not use the resend cooldown because reconciliation already supplies the
   * evidence and audit boundary.
   */
  @Transactional
  public VerificationMailDeliveryRecord replaceAfterConfirmedNotSent(
    String deliveryId,
    String accountId
  ) {
    authMapper.lockUnusedVerificationTokens(accountId);
    AuthAccountRecord account = authMapper.findAccountByIdForUpdate(accountId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    if (!"PENDING_VERIFICATION".equals(account.status())) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }

    VerificationMailDeliveryRecord latest = authMapper.findLatestVerificationMailDelivery(accountId)
      .orElseThrow(() -> new BusinessException(ErrorCode.CONFLICT));
    if (!deliveryId.equals(latest.deliveryId())) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }

    Instant now = atMillisecondPrecision(clock.instant());
    authMapper.invalidateUnusedVerificationTokens(accountId, now);
    return queue(accountId, account.email(), now, deliveryId);
  }

  @Transactional
  public boolean replaceUnavailable(
    AccountMailDeliveryJobClaim claim,
    String terminalReasonCode
  ) {
    if (deliveryJobs == null) {
      throw new IllegalStateException("Persisted Account Mail Delivery Jobs are unavailable");
    }
    VerificationMailReplacementCandidate candidate =
      authMapper.findVerificationMailReplacementCandidate(claim.deliveryId()).orElse(null);
    if (candidate == null) {
      return false;
    }

    authMapper.lockUnusedVerificationTokens(candidate.accountId());
    AuthAccountRecord account = authMapper.findAccountByIdForUpdate(candidate.accountId()).orElse(null);
    boolean shouldReplace = account != null
      && "PENDING_VERIFICATION".equals(account.status())
      && authMapper.findLatestVerificationMailDelivery(candidate.accountId())
        .map(latest -> claim.deliveryId().equals(latest.deliveryId()))
        .orElse(false);
    Instant now = atMillisecondPrecision(clock.instant());
    deliveryJobs.closeUnavailableVerification(claim, shouldReplace, terminalReasonCode);
    if (!shouldReplace) {
      return true;
    }

    authMapper.invalidateUnusedVerificationTokens(candidate.accountId(), now);
    queue(candidate.accountId(), candidate.email(), now, claim.deliveryId());
    return true;
  }

  private VerificationMailDeliveryRecord queue(String accountId, String email, Instant createdAt) {
    return queue(accountId, email, createdAt, null);
  }

  private VerificationMailDeliveryRecord queue(
    String accountId,
    String email,
    Instant createdAt,
    String replacesDeliveryId
  ) {
    createdAt = atMillisecondPrecision(createdAt);
    String verificationToken = tokenService.newRefreshToken();
    String tokenId = UUID.randomUUID().toString();
    String deliveryId = UUID.randomUUID().toString();
    Instant expiresAt = createdAt.plusSeconds(tokenTtlSeconds);
    authMapper.insertVerificationToken(new AccountVerificationTokenInsert(
      tokenId,
      accountId,
      tokenService.sha256Hex(verificationToken),
      expiresAt,
      createdAt
    ));
    authMapper.insertVerificationMailDelivery(new VerificationMailDeliveryInsert(
      deliveryId,
      accountId,
      tokenId,
      expiresAt,
      replacesDeliveryId,
      createdAt
    ));
    deliveryQueue.enqueue(new AccountMailDeliveryCommand(
      deliveryId,
      accountId,
      MailDeliveryPurpose.EMAIL_VERIFICATION,
      tokenId,
      email,
      verificationToken,
      expiresAt
    ));
    return new VerificationMailDeliveryRecord(
      deliveryId, accountId, "PENDING", null, 0, null, null, expiresAt, createdAt, createdAt
    );
  }
}
