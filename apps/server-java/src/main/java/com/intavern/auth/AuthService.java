package com.intavern.auth;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.intavern.auth.model.AuthPayloads.AuthResponse;
import com.intavern.auth.model.AuthPayloads.CapabilitiesPayload;
import com.intavern.auth.model.AuthPayloads.LogoutResponse;
import com.intavern.auth.model.AuthPayloads.MeResponse;
import com.intavern.auth.model.AuthPayloads.MenuPayload;
import com.intavern.auth.model.AuthPayloads.ProfilePayload;
import com.intavern.auth.model.AuthPayloads.QuotaPayload;
import com.intavern.auth.model.AuthPayloads.QuotaMeterPayload;
import com.intavern.auth.model.AuthPayloads.SessionPayload;
import com.intavern.auth.model.AuthPayloads.AccountPayload;
import com.intavern.auth.model.AuthPayloads.RegistrationResponse;
import com.intavern.auth.persistence.ClientMenuRecord;
import com.intavern.auth.persistence.AccountVerificationTokenRecord;
import com.intavern.auth.persistence.AuthMapper;
import com.intavern.auth.persistence.AuthRegistrationInsert;
import com.intavern.auth.persistence.AuthSessionInsert;
import com.intavern.auth.persistence.AuthSessionRecord;
import com.intavern.auth.persistence.AuthSessionRotate;
import com.intavern.auth.persistence.AuthAccountRecord;
import com.intavern.auth.persistence.FeatureFlagRecord;
import com.intavern.auth.persistence.QuotaPlanRecord;
import com.intavern.auth.persistence.VerificationMailDeliveryRecord;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.config.AppProperties;
import com.intavern.security.AuthenticatedPrincipal;
import com.intavern.security.AccessTokenLoginState;
import com.intavern.security.PasswordHasher;
import com.intavern.security.TokenService;
import com.intavern.quota.QuotaService;
import com.intavern.testconsole.TestConsoleAvailability;
import com.intavern.testconsole.TestScenarioCode;
import com.intavern.testconsole.TestScenarioRegistry;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

  private final AuthMapper authMapper;
  private final PasswordHasher passwordHasher;
  private final TokenService tokenService;
  private final Clock clock;
  private final AccessTokenLoginState accessTokenLoginState;
  private final BooleanSupplier emailVerificationBypass;
  private final boolean testConsoleAvailable;
  private final AccountVerificationMailService verificationMailService;
  private final long accessTokenTtlSeconds;
  private final long refreshTokenTtlSeconds;
  private final QuotaService quotaService;
  private final ObjectMapper objectMapper = new ObjectMapper();

  @Autowired
  public AuthService(
    AuthMapper authMapper,
    PasswordHasher passwordHasher,
    TokenService tokenService,
    AppProperties appProperties,
    Clock clock,
    AccessTokenLoginState accessTokenLoginState,
    AccountVerificationMailService verificationMailService,
    TestScenarioRegistry testScenarios,
    TestConsoleAvailability testConsoleAvailability,
    QuotaService quotaService
  ) {
    this(
      authMapper,
      passwordHasher,
      tokenService,
      appProperties.auth().accessTokenTtlSeconds(),
      appProperties.auth().refreshTokenTtlSeconds(),
      clock,
      accessTokenLoginState,
      () -> testScenarios.isActive(TestScenarioCode.EMAIL_VERIFICATION_BYPASS, "global"),
      verificationMailService,
      testConsoleAvailability.available(),
      quotaService
    );
  }

  public AuthService(
    AuthMapper authMapper,
    PasswordHasher passwordHasher,
    TokenService tokenService,
    long accessTokenTtlSeconds,
    long refreshTokenTtlSeconds,
    Clock clock,
    AccessTokenLoginState accessTokenLoginState,
    boolean emailVerificationBypass,
    long emailVerificationTokenTtlSeconds,
    AccountMailDelivery mailDelivery,
    AccountMailDeliveryStatusService deliveryStatusService
  ) {
    this(
      authMapper,
      passwordHasher,
      tokenService,
      accessTokenTtlSeconds,
      refreshTokenTtlSeconds,
      clock,
      accessTokenLoginState,
      () -> emailVerificationBypass,
      new AccountVerificationMailService(
        authMapper,
        tokenService,
        clock,
        emailVerificationTokenTtlSeconds,
        60,
        mailDelivery,
        deliveryStatusService
      ),
      true,
      null
    );
  }

  private AuthService(
    AuthMapper authMapper,
    PasswordHasher passwordHasher,
    TokenService tokenService,
    long accessTokenTtlSeconds,
    long refreshTokenTtlSeconds,
    Clock clock,
    AccessTokenLoginState accessTokenLoginState,
    BooleanSupplier emailVerificationBypass,
    AccountVerificationMailService verificationMailService,
    boolean testConsoleAvailable,
    QuotaService quotaService
  ) {
    this.authMapper = authMapper;
    this.passwordHasher = passwordHasher;
    this.tokenService = tokenService;
    this.clock = clock;
    this.accessTokenLoginState = accessTokenLoginState;
    this.emailVerificationBypass = emailVerificationBypass;
    this.testConsoleAvailable = testConsoleAvailable;
    this.verificationMailService = verificationMailService;
    this.accessTokenTtlSeconds = accessTokenTtlSeconds;
    this.refreshTokenTtlSeconds = refreshTokenTtlSeconds;
    this.quotaService = quotaService;
  }

  public long refreshTokenTtlSeconds() {
    return refreshTokenTtlSeconds;
  }

  @Transactional
  public AuthResponse login(String email, String password, RequestMeta requestMeta) {
    // Password reset takes the same Account row lock before replacing credentials and revoking sessions.
    AuthAccountRecord account = authMapper.findAccountByEmailForUpdate(email)
      .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    assertLoginAllowed(account);
    if (!passwordHasher.matches(password, account.passwordHash())) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED);
    }
    return issueSession(account, requestMeta, true);
  }

  @Transactional
  public RegistrationResponse register(String email, String password, String nickname, RequestMeta requestMeta) {
    boolean emailVerificationBypass = this.emailVerificationBypass.getAsBoolean();
    String passwordHash = passwordHasher.hash(password);
    if (authMapper.findAccountByEmail(email).isPresent()) {
      if (emailVerificationBypass) {
        throw new BusinessException(ErrorCode.CONFLICT);
      }
      return pendingRegistrationResponse();
    }

    String accountId = UUID.randomUUID().toString();
    Instant registeredAt = clock.instant();
    AuthRegistrationInsert registration = new AuthRegistrationInsert(
      accountId,
      email,
      nickname,
      passwordHash,
      emailVerificationBypass ? "ACTIVE" : "PENDING_VERIFICATION",
      "LOCAL",
      emailVerificationBypass ? registeredAt : null,
      registeredAt
    );
    if (authMapper.insertRegisteredAccount(registration) == 0) {
      if (emailVerificationBypass) {
        throw new BusinessException(ErrorCode.CONFLICT);
      }
      return pendingRegistrationResponse();
    }
    authMapper.insertRegisteredProfile(registration);
    authMapper.insertRegisteredAuthProvider(registration);
    if (emailVerificationBypass) {
      assignBaselineAccess(accountId, registeredAt);
    } else {
      verificationMailService.queueInitial(accountId, email, registeredAt);
    }

    AuthAccountRecord account = authMapper.findAccountById(accountId)
      .orElseThrow(() -> new BusinessException(ErrorCode.SYSTEM_INTERNAL_ERROR));
    AuthResponse authentication = emailVerificationBypass ? issueSession(account, requestMeta, true) : null;
    return emailVerificationBypass
      ? new RegistrationResponse(accountPayload(account), false, authentication)
      : pendingRegistrationResponse();
  }

  private RegistrationResponse pendingRegistrationResponse() {
    return new RegistrationResponse(null, true, null);
  }

  @Transactional
  public AuthResponse verifyEmail(String verificationToken, RequestMeta requestMeta) {
    Instant verifiedAt = clock.instant();
    AccountVerificationTokenRecord token = authMapper
      .findVerificationTokenForUpdate(tokenService.sha256Hex(verificationToken))
      .orElseThrow(() -> new BusinessException(ErrorCode.VERIFICATION_TOKEN_INVALID));
    if (token.usedAt() != null || token.invalidatedAt() != null || !token.expiresAt().isAfter(verifiedAt)) {
      throw new BusinessException(ErrorCode.VERIFICATION_TOKEN_INVALID);
    }
    AuthAccountRecord pendingAccount = authMapper
      .findAccountById(token.accountId())
      .orElseThrow(() -> new BusinessException(ErrorCode.VERIFICATION_TOKEN_INVALID));
    if (!"PENDING_VERIFICATION".equals(pendingAccount.status())) {
      throw new BusinessException(ErrorCode.VERIFICATION_TOKEN_INVALID);
    }
    authMapper.consumeVerificationToken(token.id(), verifiedAt);
    authMapper.activateVerifiedAccount(token.accountId(), verifiedAt);
    assignBaselineAccess(token.accountId(), verifiedAt);
    AuthAccountRecord activeAccount = authMapper
      .findAccountById(token.accountId())
      .orElseThrow(() -> new BusinessException(ErrorCode.SYSTEM_INTERNAL_ERROR));
    return issueSession(activeAccount, requestMeta, false);
  }

  @Transactional
  public EmailVerificationResendResponse resendOwnVerification(String accessToken, String requestId) {
    AuthSessionRecord session = resolveAccessSession(accessToken);
    VerificationMailDeliveryRecord delivery = verificationMailService.resend(session.accountId());
    Instant requestedAt = clock.instant();
    authMapper.insertAccountAudit(
      UUID.randomUUID().toString(),
      session.accountId(),
      "ACCOUNT_VERIFICATION_DELIVERY_RESENT_BY_OWNER",
      session.accountId(),
      requestId,
      "QUEUED;deliveryId=" + delivery.deliveryId(),
      requestedAt
    );
    return new EmailVerificationResendResponse(true);
  }

  @Transactional
  public AuthResponse refresh(String refreshToken, RequestMeta requestMeta) {
    AuthSessionRecord session = authMapper
      .findSessionByRefreshTokenHashForUpdate(tokenService.sha256Hex(refreshToken))
      .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    assertRefreshSessionValid(session);

    AuthAccountRecord account = authMapper.findAccountById(session.accountId())
      .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    assertLoginAllowed(account);

    String accessToken = tokenService.newAccessToken();
    String rotatedRefreshToken = tokenService.newRefreshToken();
    Instant now = clock.instant();
    Instant accessTokenExpiresAt = now.plusSeconds(accessTokenTtlSeconds);
    Instant expiresAt = now.plusSeconds(refreshTokenTtlSeconds);

    authMapper.rotateSession(new AuthSessionRotate(
      session.id(),
      tokenService.sha256Hex(accessToken),
      tokenService.sha256Hex(rotatedRefreshToken),
      requestMeta.ipAddress(),
      requestMeta.userAgent(),
      deviceInfoJson(requestMeta),
      expiresAt,
      accessTokenExpiresAt,
      now
    ));
    accessTokenLoginState.bind(accessToken, account.id(), accessTokenExpiresAt);

    return authResponse(account, session.id(), accessToken, rotatedRefreshToken, expiresAt, now);
  }

  @Transactional
  public LogoutResponse logout(String accessToken, String refreshToken) {
    Map<String, AuthSessionRecord> sessions = new TreeMap<>();
    if (refreshToken != null) {
      authMapper.findSessionByRefreshTokenHash(tokenService.sha256Hex(refreshToken))
        .ifPresent(session -> sessions.put(session.id(), session));
    }
    if (accessToken != null) {
      authMapper.findSessionByAccessTokenHash(tokenService.sha256Hex(accessToken))
        .ifPresent(session -> sessions.put(session.id(), session));
    }
    if (sessions.isEmpty()) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED);
    }
    Instant revokedAt = clock.instant();
    for (AuthSessionRecord session : sessions.values()) {
      authMapper.revokeSession(session.id(), revokedAt);
    }
    if (accessToken != null) {
      accessTokenLoginState.revoke(accessToken);
    }
    return new LogoutResponse(true);
  }

  @Transactional
  public MeResponse me(String accessToken) {
    AuthenticatedPrincipal principal = authenticateAccessToken(accessToken);
    authMapper.touchSession(principal.session().sessionId(), clock.instant());
    return new MeResponse(true, principal.session(), principal.account(), principal.capabilities());
  }

  public AuthenticatedPrincipal authenticateAccessToken(String accessToken) {
    String saTokenAccountId = accessTokenLoginState.accountId(accessToken);
    if (saTokenAccountId == null) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED);
    }
    AuthSessionRecord session = resolveAccessSession(accessToken);
    if (!saTokenAccountId.equals(session.accountId())) {
      accessTokenLoginState.revoke(accessToken);
      throw new BusinessException(ErrorCode.UNAUTHORIZED);
    }
    AuthAccountRecord account = authMapper.findAccountById(session.accountId())
      .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    assertLoginAllowed(account);
    return new AuthenticatedPrincipal(
      account.id(),
      new SessionPayload(session.id(), session.expiresAt(), session.lastActiveAt()),
      accountPayload(account),
      capabilities(account)
    );
  }

  private AuthResponse issueSession(
    AuthAccountRecord account,
    RequestMeta requestMeta,
    boolean passwordAuthenticated
  ) {
    String accessToken = tokenService.newAccessToken();
    String refreshToken = tokenService.newRefreshToken();
    Instant now = clock.instant();
    Instant accessTokenExpiresAt = now.plusSeconds(accessTokenTtlSeconds);
    Instant expiresAt = now.plusSeconds(refreshTokenTtlSeconds);
    String sessionId = UUID.randomUUID().toString();

    authMapper.insertSession(new AuthSessionInsert(
      sessionId,
      account.id(),
      tokenService.sha256Hex(accessToken),
      tokenService.sha256Hex(refreshToken),
      requestMeta.ipAddress(),
      requestMeta.userAgent(),
      deviceInfoJson(requestMeta),
      expiresAt,
      accessTokenExpiresAt,
      now,
      passwordAuthenticated ? now : null
    ));
    accessTokenLoginState.bind(accessToken, account.id(), accessTokenExpiresAt);

    return authResponse(account, sessionId, accessToken, refreshToken, expiresAt, now);
  }

  private AuthResponse authResponse(
    AuthAccountRecord account,
    String sessionId,
    String accessToken,
    String refreshToken,
    Instant expiresAt,
    Instant lastActiveAt
  ) {
    return new AuthResponse(
      accessToken,
      refreshToken,
      new SessionPayload(sessionId, expiresAt, lastActiveAt),
      accountPayload(account),
      capabilities(account)
    );
  }

  private AuthSessionRecord resolveAccessSession(String accessToken) {
    AuthSessionRecord session = authMapper
      .findSessionByAccessTokenHash(tokenService.sha256Hex(accessToken))
      .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    if (!"ACTIVE".equals(session.status()) || !session.accessTokenExpiresAt().isAfter(clock.instant())) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED);
    }
    return session;
  }

  private void assertRefreshSessionValid(AuthSessionRecord session) {
    if (!"ACTIVE".equals(session.status()) || !session.expiresAt().isAfter(clock.instant())) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED);
    }
  }

  private void assertLoginAllowed(AuthAccountRecord account) {
    if (!"ACTIVE".equals(account.status()) && !"PENDING_VERIFICATION".equals(account.status())) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }
  }

  private AccountPayload accountPayload(AuthAccountRecord account) {
    ProfilePayload profile = account.profileDisplayName() == null
      ? null
      : new ProfilePayload(account.profileDisplayName(), account.profileLocale(), account.profileTimezone());
    return new AccountPayload(account.id(), account.email(), account.nickname(), account.status(), profile);
  }

  private void assignBaselineAccess(String accountId, Instant assignedAt) {
    authMapper.assignRegisteredAccountRole(accountId, assignedAt);
    int assignedQuotaPlans = authMapper.assignRegisteredQuotaPlan(accountId, assignedAt);
    authMapper.assignRegisteredDefaultFeatures(accountId, assignedAt);
    if (assignedQuotaPlans != 1) {
      throw new BusinessException(ErrorCode.SYSTEM_INTERNAL_ERROR);
    }
  }

  private CapabilitiesPayload capabilities(AuthAccountRecord account) {
    String accountId = account.id();
    List<String> roles = sortedUnique(authMapper.findRoleCodesByAccountId(accountId));
    boolean active = "ACTIVE".equals(account.status());
    List<String> permissions = active
      ? sortedUnique(authMapper.findPermissionCodesByAccountId(accountId))
      : List.of();
    Map<String, Boolean> featureFlags = new LinkedHashMap<>();
    for (FeatureFlagRecord feature : authMapper.findFeatureFlagsByAccountId(accountId)) {
      featureFlags.put(feature.code(), active && feature.enabled());
    }
    List<String> enabledFeatures = featureFlags
      .entrySet()
      .stream()
      .filter(Map.Entry::getValue)
      .map(Map.Entry::getKey)
      .sorted()
      .toList();
    QuotaPayload quota = active
      ? authMapper.findCurrentQuotaByAccountId(accountId, clock.instant())
        .map(value -> quotaPayload(accountId, value)).orElse(null)
      : null;
    List<MenuPayload> menus = active ? menus(accountId) : List.of();
    return new CapabilitiesPayload(roles, permissions, featureFlags, enabledFeatures, quota, menus);
  }

  private List<MenuPayload> menus(String accountId) {
    return authMapper
      .findVisibleMenus(accountId)
      .stream()
      .filter(menu -> testConsoleAvailable || !"test-console".equals(menu.code()))
      .map(this::menuPayload)
      .toList();
  }

  private QuotaPayload quotaPayload(String accountId, QuotaPlanRecord quota) {
    return new QuotaPayload(
      quota.quotaPlanRevisionId(),
      quota.planCode(),
      quota.planName(),
      quota.dailyTurnLimit(),
      quota.dailyTokenLimit(),
      quota.maxCharacterCount(),
      quota.maxActiveSessionCount(),
      quota.canUploadCustomWorld(),
      quota.canUsePremiumModels(),
      quota.effectiveFrom(),
      quota.effectiveTo(),
      quotaService == null ? List.of() : quotaService.meters(
        accountId, quota.quotaPlanRevisionId(), clock.instant()
      ).stream().map(meter -> new QuotaMeterPayload(
        meter.metric().name(),
        meter.windowUnit().name(),
        meter.windowSize(),
        meter.limit(),
        meter.consumed(),
        meter.reserved(),
        meter.adjustment(),
        meter.remaining(),
        meter.windowStart(),
        meter.resetAt()
      )).toList()
    );
  }

  private MenuPayload menuPayload(ClientMenuRecord menu) {
    return new MenuPayload(
      menu.clientApplicationCode(),
      menu.code(),
      menu.name(),
      menu.path(),
      menu.icon(),
      menu.parentId(),
      menu.menuType(),
      menu.sortNo()
    );
  }

  private List<String> sortedUnique(List<String> values) {
    return new ArrayList<>(values.stream().distinct().sorted().toList());
  }

  private String deviceInfoJson(RequestMeta requestMeta) {
    try {
      return objectMapper.writeValueAsString(requestMeta.deviceInfo() == null ? Map.of() : requestMeta.deviceInfo());
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException("Unable to serialize auth device info", exception);
    }
  }

  public record RequestMeta(
    String ipAddress,
    String userAgent,
    Map<String, Object> deviceInfo
  ) {
  }

  public record EmailVerificationResendResponse(boolean accepted) {
  }
}
