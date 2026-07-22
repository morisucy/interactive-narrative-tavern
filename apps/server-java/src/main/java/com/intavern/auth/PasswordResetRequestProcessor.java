package com.intavern.auth;

import com.intavern.auth.persistence.PasswordResetAccountRecord;
import com.intavern.auth.persistence.PasswordResetDeliveryInsert;
import com.intavern.auth.persistence.PasswordResetMapper;
import com.intavern.auth.persistence.PasswordResetTokenInsert;
import com.intavern.config.PasswordResetProperties;
import com.intavern.security.TokenService;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class PasswordResetRequestProcessor {

  private static final Logger LOGGER = LoggerFactory.getLogger(PasswordResetRequestProcessor.class);
  private static final String DELIVERY_STATE_UNCONFIRMED = "DELIVERY_STATE_UNCONFIRMED";
  private static final String MAIL_DELIVERY_UNCLASSIFIED = "MAIL_DELIVERY_UNCLASSIFIED";

  private final PasswordResetMapper mapper;
  private final TokenService tokenService;
  private final Clock clock;
  private final PasswordResetProperties properties;
  private final AccountMailDelivery mailDelivery;
  private final AccountMailDeliveryStatusService deliveryStatus;

  public PasswordResetRequestProcessor(
    PasswordResetMapper mapper,
    TokenService tokenService,
    Clock clock,
    PasswordResetProperties properties,
    AccountMailDelivery mailDelivery,
    AccountMailDeliveryStatusService deliveryStatus
  ) {
    this.mapper = mapper;
    this.tokenService = tokenService;
    this.clock = clock;
    this.properties = properties;
    this.mailDelivery = mailDelivery;
    this.deliveryStatus = deliveryStatus;
  }

  @Transactional
  public void process(String email, String requestId) {
    PasswordResetAccountRecord candidate = mapper.findAccountByEmail(email).orElse(null);
    if (candidate == null || candidate.passwordHash() == null) {
      return;
    }

    // Confirmation locks a token before its Account. Requests use the same order.
    mapper.lockLiveTokens(candidate.id());
    PasswordResetAccountRecord account = mapper.findAccountByIdForUpdate(candidate.id()).orElse(null);
    if (account == null || account.passwordHash() == null || !email.equals(account.email())) {
      return;
    }

    Instant now = clock.instant();
    if (mapper.findLatestDelivery(account.id())
      .filter(delivery -> delivery.createdAt().plusSeconds(properties.requestCooldownSeconds()).isAfter(now))
      .isPresent()) {
      return;
    }

    mapper.invalidateLiveTokens(account.id(), now);
    String rawToken = tokenService.newRefreshToken();
    String tokenId = UUID.randomUUID().toString();
    String deliveryId = UUID.randomUUID().toString();
    Instant expiresAt = now.plusSeconds(properties.tokenTtlSeconds());
    mapper.insertToken(new PasswordResetTokenInsert(
      tokenId, account.id(), tokenService.sha256Hex(rawToken), expiresAt, now
    ));
    mapper.insertDelivery(new PasswordResetDeliveryInsert(deliveryId, account.id(), tokenId, expiresAt, now));
    mapper.insertAudit(
      UUID.randomUUID().toString(), "ACCOUNT_PASSWORD_RESET_REQUESTED", account.id(), requestId, "QUEUED", now
    );
    deliverAfterCommit(deliveryId, account.id(), account.email(), rawToken, expiresAt);
  }

  private void deliverAfterCommit(
    String deliveryId,
    String accountId,
    String email,
    String rawToken,
    Instant expiresAt
  ) {
    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
      @Override
      public void afterCommit() {
        attemptDelivery(deliveryId, accountId, email, rawToken, expiresAt);
      }
    });
  }

  private void attemptDelivery(
    String deliveryId,
    String accountId,
    String email,
    String rawToken,
    Instant expiresAt
  ) {
    Instant attemptedAt = clock.instant();
    try {
      mailDelivery.deliver(new AccountMailDeliveryCommand(
        deliveryId, accountId, MailDeliveryPurpose.PASSWORD_RESET, email, rawToken, expiresAt
      ));
    } catch (MailDeliveryFailure failure) {
      LOGGER.warn(
        "Password reset mail delivery failed deliveryId={} failureClass={} errorCode={}",
        deliveryId,
        failure.failureClass(),
        failure.errorCode()
      );
      markFailure(deliveryId, failure.failureClass(), failure.errorCode(), attemptedAt);
      return;
    } catch (RuntimeException exception) {
      LOGGER.warn("Password reset mail delivery failed without a classification deliveryId={}", deliveryId);
      markFailure(
        deliveryId,
        MailDeliveryFailureClass.INDETERMINATE,
        MAIL_DELIVERY_UNCLASSIFIED,
        attemptedAt
      );
      return;
    }
    try {
      deliveryStatus.markSent(deliveryId, attemptedAt);
    } catch (RuntimeException exception) {
      // Sending succeeded, but persistence may or may not have committed the SENT decision.
      LOGGER.error("Password reset mail sent but status update failed deliveryId={}", deliveryId);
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
      deliveryStatus.markFailure(deliveryId, failureClass, errorCode, attemptedAt);
    } catch (RuntimeException exception) {
      LOGGER.error("Password reset mail failure status update failed deliveryId={}", deliveryId);
    }
  }
}
