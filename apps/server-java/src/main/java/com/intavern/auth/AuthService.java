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
import com.intavern.auth.model.AuthPayloads.SessionPayload;
import com.intavern.auth.model.AuthPayloads.UserPayload;
import com.intavern.auth.persistence.AdminMenuRecord;
import com.intavern.auth.persistence.AuthMapper;
import com.intavern.auth.persistence.AuthRegistrationInsert;
import com.intavern.auth.persistence.AuthSessionInsert;
import com.intavern.auth.persistence.AuthSessionRecord;
import com.intavern.auth.persistence.AuthSessionRotate;
import com.intavern.auth.persistence.AuthUserRecord;
import com.intavern.auth.persistence.FeatureFlagRecord;
import com.intavern.auth.persistence.QuotaPlanRecord;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.config.AppProperties;
import com.intavern.security.AuthenticatedPrincipal;
import com.intavern.security.PasswordHasher;
import com.intavern.security.TokenService;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

  private final AuthMapper authMapper;
  private final PasswordHasher passwordHasher;
  private final TokenService tokenService;
  private final Clock clock;
  private final long accessTokenTtlSeconds;
  private final long refreshTokenTtlSeconds;
  private final ObjectMapper objectMapper = new ObjectMapper();

  @Autowired
  public AuthService(
    AuthMapper authMapper,
    PasswordHasher passwordHasher,
    TokenService tokenService,
    AppProperties appProperties,
    Clock clock
  ) {
    this(
      authMapper,
      passwordHasher,
      tokenService,
      appProperties.auth().accessTokenTtlSeconds(),
      appProperties.auth().refreshTokenTtlSeconds(),
      clock
    );
  }

  public AuthService(
    AuthMapper authMapper,
    PasswordHasher passwordHasher,
    TokenService tokenService,
    long accessTokenTtlSeconds,
    long refreshTokenTtlSeconds,
    Clock clock
  ) {
    this.authMapper = authMapper;
    this.passwordHasher = passwordHasher;
    this.tokenService = tokenService;
    this.clock = clock;
    this.accessTokenTtlSeconds = accessTokenTtlSeconds;
    this.refreshTokenTtlSeconds = refreshTokenTtlSeconds;
  }

  public long refreshTokenTtlSeconds() {
    return refreshTokenTtlSeconds;
  }

  @Transactional
  public AuthResponse login(String email, String password, RequestMeta requestMeta) {
    AuthUserRecord user = authMapper.findUserByEmail(email).orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    assertActive(user);
    if (!passwordHasher.matches(password, user.passwordHash())) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED);
    }
    return issueSession(user, requestMeta);
  }

  @Transactional
  public AuthResponse register(String email, String password, String nickname, RequestMeta requestMeta) {
    if (authMapper.findUserByEmail(email).isPresent()) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }

    String userId = UUID.randomUUID().toString();
    Instant registeredAt = clock.instant();
    AuthRegistrationInsert registration = new AuthRegistrationInsert(
      userId,
      email,
      nickname,
      passwordHasher.hash(password),
      registeredAt
    );
    authMapper.insertRegisteredUser(registration);
    authMapper.insertRegisteredProfile(registration);
    authMapper.insertRegisteredAuthProvider(registration);
    authMapper.assignRegisteredUserRole(userId, registeredAt);
    authMapper.assignRegisteredUserQuota(userId, registeredAt);
    authMapper.assignRegisteredQuotaPlan(userId, registeredAt);
    authMapper.assignRegisteredDefaultFeatures(userId, registeredAt);

    AuthUserRecord user = authMapper.findUserById(userId).orElseThrow(() -> new BusinessException(ErrorCode.SYSTEM_INTERNAL_ERROR));
    return issueSession(user, requestMeta);
  }

  @Transactional
  public AuthResponse refresh(String refreshToken, RequestMeta requestMeta) {
    AuthSessionRecord session = authMapper
      .findSessionByRefreshTokenHash(tokenService.sha256Hex(refreshToken))
      .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    assertRefreshSessionValid(session);

    AuthUserRecord user = authMapper.findUserById(session.userId()).orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    assertActive(user);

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

    return authResponse(user, session.id(), accessToken, rotatedRefreshToken, expiresAt, now);
  }

  @Transactional
  public LogoutResponse logout(String accessToken) {
    AuthSessionRecord session = resolveAccessSession(accessToken);
    authMapper.revokeSession(session.id(), clock.instant());
    return new LogoutResponse(true);
  }

  @Transactional
  public MeResponse me(String accessToken) {
    AuthenticatedPrincipal principal = authenticateAccessToken(accessToken);
    authMapper.touchSession(principal.session().sessionId(), clock.instant());
    return new MeResponse(true, principal.session(), principal.user(), principal.capabilities());
  }

  public AuthenticatedPrincipal authenticateAccessToken(String accessToken) {
    AuthSessionRecord session = resolveAccessSession(accessToken);
    AuthUserRecord user = authMapper.findUserById(session.userId()).orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    assertActive(user);
    return new AuthenticatedPrincipal(
      user.id(),
      new SessionPayload(session.id(), session.expiresAt(), session.lastActiveAt()),
      userPayload(user),
      capabilities(user.id())
    );
  }

  private AuthResponse issueSession(AuthUserRecord user, RequestMeta requestMeta) {
    String accessToken = tokenService.newAccessToken();
    String refreshToken = tokenService.newRefreshToken();
    Instant now = clock.instant();
    Instant accessTokenExpiresAt = now.plusSeconds(accessTokenTtlSeconds);
    Instant expiresAt = now.plusSeconds(refreshTokenTtlSeconds);
    String sessionId = UUID.randomUUID().toString();

    authMapper.insertSession(new AuthSessionInsert(
      sessionId,
      user.id(),
      tokenService.sha256Hex(accessToken),
      tokenService.sha256Hex(refreshToken),
      requestMeta.ipAddress(),
      requestMeta.userAgent(),
      deviceInfoJson(requestMeta),
      expiresAt,
      accessTokenExpiresAt,
      now
    ));

    return authResponse(user, sessionId, accessToken, refreshToken, expiresAt, now);
  }

  private AuthResponse authResponse(
    AuthUserRecord user,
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
      userPayload(user),
      capabilities(user.id())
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

  private void assertActive(AuthUserRecord user) {
    if (!"ACTIVE".equals(user.status())) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }
  }

  private UserPayload userPayload(AuthUserRecord user) {
    ProfilePayload profile = user.profileDisplayName() == null
      ? null
      : new ProfilePayload(user.profileDisplayName(), user.profileLocale(), user.profileTimezone());
    return new UserPayload(user.id(), user.email(), user.nickname(), user.role(), user.status(), profile);
  }

  private CapabilitiesPayload capabilities(String userId) {
    List<String> roles = sortedUnique(authMapper.findRoleCodesByUserId(userId));
    List<String> permissions = sortedUnique(authMapper.findPermissionCodesByUserId(userId));
    Map<String, Boolean> featureFlags = new LinkedHashMap<>();
    for (FeatureFlagRecord feature : authMapper.findFeatureFlagsByUserId(userId)) {
      featureFlags.put(feature.code(), feature.enabled());
    }
    List<String> enabledFeatures = featureFlags
      .entrySet()
      .stream()
      .filter(Map.Entry::getValue)
      .map(Map.Entry::getKey)
      .sorted()
      .toList();
    QuotaPayload quota = authMapper.findCurrentQuotaByUserId(userId, clock.instant()).map(this::quotaPayload).orElse(null);
    List<MenuPayload> menus = menus(permissions, featureFlags);
    return new CapabilitiesPayload(roles, permissions, featureFlags, enabledFeatures, quota, menus);
  }

  private List<MenuPayload> menus(List<String> permissions, Map<String, Boolean> featureFlags) {
    if (!Boolean.TRUE.equals(featureFlags.get("admin.portal"))) {
      return List.of();
    }
    return authMapper
      .findVisibleMenus()
      .stream()
      .filter(menu -> menu.requiredPermissionCode() == null || permissions.contains(menu.requiredPermissionCode()))
      .map(this::menuPayload)
      .toList();
  }

  private QuotaPayload quotaPayload(QuotaPlanRecord quota) {
    return new QuotaPayload(
      quota.planCode(),
      quota.planName(),
      quota.dailyTurnLimit(),
      quota.dailyTokenLimit(),
      quota.maxCharacterCount(),
      quota.maxActiveSessionCount(),
      quota.canUploadCustomWorld(),
      quota.canUsePremiumModels(),
      quota.effectiveFrom(),
      quota.effectiveTo()
    );
  }

  private MenuPayload menuPayload(AdminMenuRecord menu) {
    return new MenuPayload(menu.code(), menu.name(), menu.path(), menu.icon(), menu.parentId(), menu.menuType(), menu.sortNo());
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
}
