package com.intavern.auth;

import com.intavern.auth.persistence.AccountVerificationTokenInsert;
import com.intavern.auth.persistence.AuthAccountRecord;
import com.intavern.auth.persistence.AuthMapper;
import com.intavern.auth.persistence.VerificationMailDeliveryInsert;
import com.intavern.auth.persistence.VerificationMailDeliveryRecord;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.config.EmailVerificationProperties;
import com.intavern.security.TokenService;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class AccountVerificationMailService {

  private static final Logger LOGGER = LoggerFactory.getLogger(AccountVerificationMailService.class);
  private static final String DELIVERY_UNAVAILABLE = "DELIVERY_UNAVAILABLE";

  private final AuthMapper authMapper;
  private final TokenService tokenService;
  private final Clock clock;
  private final long tokenTtlSeconds;
  private final long resendCooldownSeconds;
  private final AccountMailDelivery mailDelivery;
  private final VerificationDeliveryStatusService deliveryStatusService;
  private final TaskExecutor deliveryExecutor;

  @Autowired
  public AccountVerificationMailService(
    AuthMapper authMapper,
    TokenService tokenService,
    Clock clock,
    EmailVerificationProperties properties,
    AccountMailDelivery mailDelivery,
    VerificationDeliveryStatusService deliveryStatusService,
    @Qualifier("verificationDeliveryExecutor") TaskExecutor deliveryExecutor
  ) {
    this(
      authMapper,
      tokenService,
      clock,
      properties.tokenTtlSeconds(),
      properties.resendCooldownSeconds(),
      mailDelivery,
      deliveryStatusService,
      deliveryExecutor
    );
  }

  AccountVerificationMailService(
    AuthMapper authMapper,
    TokenService tokenService,
    Clock clock,
    long tokenTtlSeconds,
    long resendCooldownSeconds,
    AccountMailDelivery mailDelivery
  ) {
    this(
      authMapper, tokenService, clock, tokenTtlSeconds, resendCooldownSeconds,
      mailDelivery, new VerificationDeliveryStatusService(authMapper), new SyncTaskExecutor()
    );
  }

  AccountVerificationMailService(
    AuthMapper authMapper,
    TokenService tokenService,
    Clock clock,
    long tokenTtlSeconds,
    long resendCooldownSeconds,
    AccountMailDelivery mailDelivery,
    VerificationDeliveryStatusService deliveryStatusService,
    TaskExecutor deliveryExecutor
  ) {
    this.authMapper = authMapper;
    this.tokenService = tokenService;
    this.clock = clock;
    this.tokenTtlSeconds = tokenTtlSeconds;
    this.resendCooldownSeconds = resendCooldownSeconds;
    this.mailDelivery = mailDelivery;
    this.deliveryStatusService = deliveryStatusService;
    this.deliveryExecutor = deliveryExecutor;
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

    Instant now = clock.instant();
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

  private VerificationMailDeliveryRecord queue(String accountId, String email, Instant createdAt) {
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
      createdAt
    ));
    deliverAfterCommit(deliveryId, email, verificationToken, expiresAt);
    return new VerificationMailDeliveryRecord(
      deliveryId, accountId, "PENDING", 0, null, null, expiresAt, createdAt, createdAt
    );
  }

  private void deliverAfterCommit(String deliveryId, String email, String token, Instant expiresAt) {
    Runnable submit = () -> submitDelivery(deliveryId, email, token, expiresAt);
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
      submit.run();
      return;
    }
    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
      @Override
      public void afterCommit() {
        submit.run();
      }
    });
  }

  private void submitDelivery(String deliveryId, String email, String token, Instant expiresAt) {
    try {
      deliveryExecutor.execute(() -> attemptDelivery(deliveryId, email, token, expiresAt));
    } catch (RuntimeException exception) {
      LOGGER.error("Verification mail delivery queue rejected deliveryId={}", deliveryId);
      markRetryableFailure(deliveryId, clock.instant());
    }
  }

  private void attemptDelivery(String deliveryId, String email, String token, Instant expiresAt) {
    Instant attemptedAt = clock.instant();
    try {
      mailDelivery.deliver(new AccountMailDeliveryCommand(
        deliveryId, MailDeliveryPurpose.EMAIL_VERIFICATION, email, token, expiresAt
      ));
    } catch (RuntimeException exception) {
      LOGGER.warn("Verification mail delivery failed deliveryId={}", deliveryId);
      markRetryableFailure(deliveryId, attemptedAt);
      return;
    }
    try {
      deliveryStatusService.markSent(deliveryId, attemptedAt);
    } catch (RuntimeException exception) {
      // The committed PENDING row preserves uncertainty for support inspection.
      LOGGER.error("Verification mail sent but status update failed deliveryId={}", deliveryId);
    }
  }

  private void markRetryableFailure(String deliveryId, Instant attemptedAt) {
    try {
      deliveryStatusService.markRetryableFailure(deliveryId, DELIVERY_UNAVAILABLE, attemptedAt);
    } catch (RuntimeException exception) {
      LOGGER.error("Verification mail failure status update failed deliveryId={}", deliveryId);
    }
  }
}
