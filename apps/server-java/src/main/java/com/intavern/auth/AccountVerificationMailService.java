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
  private static final String DELIVERY_QUEUE_REJECTED = "DELIVERY_QUEUE_REJECTED";
  private static final String DELIVERY_STATE_UNCONFIRMED = "DELIVERY_STATE_UNCONFIRMED";
  private static final String MAIL_DELIVERY_UNCLASSIFIED = "MAIL_DELIVERY_UNCLASSIFIED";

  private final AuthMapper authMapper;
  private final TokenService tokenService;
  private final Clock clock;
  private final long tokenTtlSeconds;
  private final long resendCooldownSeconds;
  private final AccountMailDelivery mailDelivery;
  private final AccountMailDeliveryStatusService deliveryStatusService;
  private final TaskExecutor deliveryExecutor;

  @Autowired
  public AccountVerificationMailService(
    AuthMapper authMapper,
    TokenService tokenService,
    Clock clock,
    EmailVerificationProperties properties,
    AccountMailDelivery mailDelivery,
    AccountMailDeliveryStatusService deliveryStatusService,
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
    AccountMailDelivery mailDelivery,
    AccountMailDeliveryStatusService deliveryStatusService
  ) {
    this(
      authMapper, tokenService, clock, tokenTtlSeconds, resendCooldownSeconds,
      mailDelivery, deliveryStatusService, new SyncTaskExecutor()
    );
  }

  AccountVerificationMailService(
    AuthMapper authMapper,
    TokenService tokenService,
    Clock clock,
    long tokenTtlSeconds,
    long resendCooldownSeconds,
    AccountMailDelivery mailDelivery,
    AccountMailDeliveryStatusService deliveryStatusService,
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
    deliverAfterCommit(deliveryId, accountId, email, verificationToken, expiresAt);
    return new VerificationMailDeliveryRecord(
      deliveryId, accountId, "PENDING", null, 0, null, null, expiresAt, createdAt, createdAt
    );
  }

  private void deliverAfterCommit(
    String deliveryId,
    String accountId,
    String email,
    String token,
    Instant expiresAt
  ) {
    Runnable submit = () -> submitDelivery(deliveryId, accountId, email, token, expiresAt);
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

  private void submitDelivery(
    String deliveryId,
    String accountId,
    String email,
    String token,
    Instant expiresAt
  ) {
    try {
      deliveryExecutor.execute(() -> attemptDelivery(deliveryId, accountId, email, token, expiresAt));
    } catch (RuntimeException exception) {
      LOGGER.error("Verification mail delivery queue rejected deliveryId={}", deliveryId);
      markFailure(
        deliveryId,
        MailDeliveryFailureClass.TRANSIENT,
        DELIVERY_QUEUE_REJECTED,
        clock.instant()
      );
    }
  }

  private void attemptDelivery(
    String deliveryId,
    String accountId,
    String email,
    String token,
    Instant expiresAt
  ) {
    Instant attemptedAt = clock.instant();
    try {
      mailDelivery.deliver(new AccountMailDeliveryCommand(
        deliveryId, accountId, MailDeliveryPurpose.EMAIL_VERIFICATION, email, token, expiresAt
      ));
    } catch (MailDeliveryFailure failure) {
      LOGGER.warn(
        "Verification mail delivery failed deliveryId={} failureClass={} errorCode={}",
        deliveryId,
        failure.failureClass(),
        failure.errorCode()
      );
      markFailure(deliveryId, failure.failureClass(), failure.errorCode(), attemptedAt);
      return;
    } catch (RuntimeException exception) {
      LOGGER.warn("Verification mail delivery failed without a classification deliveryId={}", deliveryId);
      markFailure(
        deliveryId,
        MailDeliveryFailureClass.INDETERMINATE,
        MAIL_DELIVERY_UNCLASSIFIED,
        attemptedAt
      );
      return;
    }
    try {
      deliveryStatusService.markSent(deliveryId, attemptedAt);
    } catch (RuntimeException exception) {
      // Sending succeeded, but persistence may or may not have committed the SENT decision.
      LOGGER.error("Verification mail sent but status update failed deliveryId={}", deliveryId);
      markFailure(
        deliveryId,
        MailDeliveryFailureClass.INDETERMINATE,
        DELIVERY_STATE_UNCONFIRMED,
        attemptedAt
      );
    }
  }

  private void markFailure(
    String deliveryId,
    MailDeliveryFailureClass failureClass,
    String errorCode,
    Instant attemptedAt
  ) {
    try {
      deliveryStatusService.markFailure(deliveryId, failureClass, errorCode, attemptedAt);
    } catch (RuntimeException exception) {
      LOGGER.error("Verification mail failure status update failed deliveryId={}", deliveryId);
    }
  }
}
