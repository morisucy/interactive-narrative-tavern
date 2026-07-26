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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.intavern.common.persistence.DatabaseTime.atMillisecondPrecision;

@Service
public class PasswordResetRequestProcessor {

  private final PasswordResetMapper mapper;
  private final TokenService tokenService;
  private final Clock clock;
  private final PasswordResetProperties properties;
  private final AccountMailDeliveryQueue deliveryQueue;

  public PasswordResetRequestProcessor(
    PasswordResetMapper mapper,
    TokenService tokenService,
    Clock clock,
    PasswordResetProperties properties,
    AccountMailDeliveryQueue deliveryQueue
  ) {
    this.mapper = mapper;
    this.tokenService = tokenService;
    this.clock = clock;
    this.properties = properties;
    this.deliveryQueue = deliveryQueue;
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

    Instant now = atMillisecondPrecision(clock.instant());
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
    deliveryQueue.enqueue(new AccountMailDeliveryCommand(
      deliveryId,
      account.id(),
      MailDeliveryPurpose.PASSWORD_RESET,
      tokenId,
      account.email(),
      rawToken,
      expiresAt
    ));
  }
}
