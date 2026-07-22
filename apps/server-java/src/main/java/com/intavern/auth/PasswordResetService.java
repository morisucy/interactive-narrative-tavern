package com.intavern.auth;

import com.intavern.auth.persistence.PasswordResetAccountRecord;
import com.intavern.auth.persistence.PasswordResetMapper;
import com.intavern.auth.persistence.PasswordResetTokenRecord;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.security.PasswordHasher;
import com.intavern.security.TokenService;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PasswordResetService {

  private static final Logger LOGGER = LoggerFactory.getLogger(PasswordResetService.class);

  private final PasswordResetMapper mapper;
  private final TokenService tokenService;
  private final PasswordHasher passwordHasher;
  private final Clock clock;
  private final PasswordResetRateLimiter rateLimiter;
  private final PasswordResetRequestProcessor requestProcessor;
  private final TaskExecutor executor;

  public PasswordResetService(
    PasswordResetMapper mapper,
    TokenService tokenService,
    PasswordHasher passwordHasher,
    Clock clock,
    PasswordResetRateLimiter rateLimiter,
    PasswordResetRequestProcessor requestProcessor,
    @Qualifier("passwordResetExecutor") TaskExecutor executor
  ) {
    this.mapper = mapper;
    this.tokenService = tokenService;
    this.passwordHasher = passwordHasher;
    this.clock = clock;
    this.rateLimiter = rateLimiter;
    this.requestProcessor = requestProcessor;
    this.executor = executor;
  }

  public PasswordResetRequestResponse request(String email, String sourceIp, String requestId) {
    rateLimiter.check(email, sourceIp);
    try {
      executor.execute(() -> requestProcessor.process(email, requestId));
    } catch (RuntimeException exception) {
      LOGGER.error("Password reset request queue rejected capability=mail.delivery");
    }
    return new PasswordResetRequestResponse(true);
  }

  @Transactional
  public PasswordResetConfirmationResponse confirm(String rawToken, String newPassword, String requestId) {
    String tokenHash = tokenService.sha256Hex(rawToken);
    Instant now = clock.instant();
    PasswordResetTokenRecord candidate = mapper.findToken(tokenHash)
      .filter(token -> valid(token, now))
      .orElseThrow(this::invalidToken);

    String passwordHash = passwordHasher.hash(newPassword);
    PasswordResetTokenRecord token = mapper.findTokenForUpdate(tokenHash)
      .filter(locked -> valid(locked, now))
      .orElseThrow(this::invalidToken);
    PasswordResetAccountRecord account = mapper.findAccountByIdForUpdate(token.accountId())
      .filter(found -> found.passwordHash() != null)
      .orElseThrow(this::invalidToken);
    if (!candidate.id().equals(token.id()) || mapper.consumeToken(token.id(), now) != 1) {
      throw invalidToken();
    }
    if (mapper.updatePassword(account.id(), passwordHash, now) != 1) {
      throw new BusinessException(ErrorCode.SYSTEM_INTERNAL_ERROR);
    }
    int revokedSessions = mapper.revokeActiveSessions(account.id(), now);
    mapper.insertAudit(
      UUID.randomUUID().toString(), "ACCOUNT_PASSWORD_RESET_COMPLETED", account.id(), requestId,
      "PASSWORD_REPLACED;revokedSessions=" + revokedSessions, now
    );
    return new PasswordResetConfirmationResponse(true);
  }

  private boolean valid(PasswordResetTokenRecord token, Instant now) {
    return token.usedAt() == null && token.invalidatedAt() == null && token.expiresAt().isAfter(now);
  }

  private BusinessException invalidToken() {
    return new BusinessException(ErrorCode.PASSWORD_RESET_TOKEN_INVALID);
  }

  public record PasswordResetRequestResponse(boolean accepted) {
  }

  public record PasswordResetConfirmationResponse(boolean ok) {
  }
}
