package com.intavern.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.intavern.auth.persistence.ClientMenuRecord;
import com.intavern.auth.persistence.AccountVerificationTokenInsert;
import com.intavern.auth.persistence.AccountVerificationTokenRecord;
import com.intavern.auth.persistence.AuthMapper;
import com.intavern.auth.persistence.AuthRegistrationInsert;
import com.intavern.auth.persistence.AuthSessionInsert;
import com.intavern.auth.persistence.AuthSessionRecord;
import com.intavern.auth.persistence.AuthSessionRotate;
import com.intavern.auth.persistence.AuthAccountRecord;
import com.intavern.auth.persistence.FeatureFlagRecord;
import com.intavern.auth.persistence.QuotaPlanRecord;
import com.intavern.auth.persistence.VerificationMailDeliveryInsert;
import com.intavern.auth.persistence.VerificationMailDeliveryRecord;
import com.intavern.auth.persistence.VerificationMailReplacementCandidate;
import com.intavern.common.error.GlobalExceptionHandler;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.web.TraceIdFilter;
import com.intavern.security.AccessTokenLoginState;
import com.intavern.security.PasswordHasher;
import com.intavern.security.TokenService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class AuthControllerTest {

  private final ObjectMapper objectMapper = new ObjectMapper();
  private InMemoryAuthMapper authMapper;
  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    authMapper = new InMemoryAuthMapper();
    Clock clock = Clock.fixed(Instant.parse("2026-07-09T12:00:00Z"), ZoneOffset.UTC);
    ApiResponseFactory responses = new ApiResponseFactory(clock);
    AuthService authService = new AuthService(
      authMapper,
      new PasswordHasher(),
      new TokenService(),
      86_400,
      604_800,
      clock,
      new TestAccessTokenLoginState(),
      true,
      1_800,
      command -> { }
    );
    mockMvc = MockMvcBuilders
      .standaloneSetup(new AuthController(authService, false, responses))
      .setControllerAdvice(new GlobalExceptionHandler(responses))
      .addFilters(new TraceIdFilter())
      .build();
  }

  @Test
  void loginMeRefreshAndLogoutUseStableFrontendPayload() throws Exception {
    MvcResult login = mockMvc.perform(post("/api/v1/auth/login")
        .contentType(MediaType.APPLICATION_JSON)
        .content("""
          {"email":"tester@example.com","password":"Tester123456!"}
          """))
      .andExpect(status().isOk())
      .andExpect(cookie().exists("refresh_token"))
      .andExpect(jsonPath("$.code").value("SUCCESS"))
      .andExpect(jsonPath("$.data.accessToken").isString())
      .andExpect(jsonPath("$.data.refreshToken").doesNotExist())
      .andExpect(jsonPath("$.data.session.sessionId").isString())
      .andExpect(jsonPath("$.data.account.accountId").value("user-tester"))
      .andExpect(jsonPath("$.data.account.email").value("tester@example.com"))
      .andExpect(jsonPath("$.data.capabilities.roles[0]").value("TESTER"))
      .andExpect(jsonPath("$.data.capabilities.permissionCodes[0]").value("account.profile.update"))
      .andExpect(jsonPath("$.data.capabilities.featureFlags['gameplay.core']").value(true))
      .andExpect(jsonPath("$.data.capabilities.enabledFeatures[0]").value("admin.portal"))
      .andExpect(jsonPath("$.data.capabilities.currentQuota.planCode").value("TESTER_FULL"))
      .andExpect(jsonPath("$.data.capabilities.menus[0].code").value("account"))
      .andReturn();
    assertThat(authMapper.lastQuotaEvaluationAt).isEqualTo(Instant.parse("2026-07-09T12:00:00Z"));

    JsonNode loginBody = objectMapper.readTree(login.getResponse().getContentAsString());
    String accessToken = loginBody.at("/data/accessToken").asText();
    String sessionId = loginBody.at("/data/session/sessionId").asText();
    String refreshToken = login.getResponse().getCookie("refresh_token").getValue();

    mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + accessToken))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.authenticated").value(true))
      .andExpect(jsonPath("$.data.session.sessionId").value(sessionId))
      .andExpect(jsonPath("$.data.account.accountId").value("user-tester"))
      .andExpect(jsonPath("$.data.capabilities.permissionCodes[2]").value("auth.me.read"));

    MvcResult refresh = mockMvc.perform(post("/api/v1/auth/refresh").cookie(new jakarta.servlet.http.Cookie("refresh_token", refreshToken)))
      .andExpect(status().isOk())
      .andExpect(cookie().exists("refresh_token"))
      .andExpect(jsonPath("$.data.accessToken").isString())
      .andExpect(jsonPath("$.data.refreshToken").doesNotExist())
      .andReturn();

    JsonNode refreshBody = objectMapper.readTree(refresh.getResponse().getContentAsString());
    String rotatedAccessToken = refreshBody.at("/data/accessToken").asText();

    mockMvc.perform(post("/api/v1/auth/logout").header("Authorization", "Bearer " + rotatedAccessToken))
      .andExpect(status().isOk())
      .andExpect(cookie().maxAge("refresh_token", 0))
      .andExpect(jsonPath("$.data.ok").value(true));

    mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + rotatedAccessToken))
      .andExpect(status().isUnauthorized())
      .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
  }

  @Test
  void localBypassRegistrationCreatesActiveAccountAndIssuesSession() throws Exception {
    mockMvc.perform(post("/api/v1/auth/register")
        .contentType(MediaType.APPLICATION_JSON)
        .content("""
          {"email":"new-user@example.com","password":"User123456!","nickname":"newbie"}
          """))
      .andExpect(status().isOk())
      .andExpect(cookie().exists("refresh_token"))
      .andExpect(jsonPath("$.data.verificationRequired").value(false))
      .andExpect(jsonPath("$.data.authentication.accessToken").isString())
      .andExpect(jsonPath("$.data.account.email").value("new-user@example.com"))
      .andExpect(jsonPath("$.data.account.nickname").value("newbie"))
      .andExpect(jsonPath("$.data.account.status").value("ACTIVE"))
      .andExpect(jsonPath("$.data.authentication.capabilities.roles[0]").value("USER"))
      .andExpect(jsonPath("$.data.authentication.capabilities.currentQuota.planCode").value("FREE"));
  }

  private static final class TestAccessTokenLoginState implements AccessTokenLoginState {
    private final Map<String, String> accountIdsByToken = new LinkedHashMap<>();

    @Override
    public void bind(String accessToken, String accountId, Instant expiresAt) {
      accountIdsByToken.put(accessToken, accountId);
    }

    @Override
    public String accountId(String accessToken) {
      return accountIdsByToken.get(accessToken);
    }

    @Override
    public void revoke(String accessToken) {
      accountIdsByToken.remove(accessToken);
    }
  }

  private static final class InMemoryAuthMapper implements AuthMapper {
    private Instant lastQuotaEvaluationAt;

    private final AuthAccountRecord tester = new AuthAccountRecord(
      "user-tester",
      "tester@example.com",
      "tester",
      "scrypt$7c86824441d27285$6d22dfa4b3c565d037d8df518a88569be667b7ddfa2201fd425874638d257d90b7433e1a7fba603dc566bc6e56973c7df21b5d7ab4e3b40d2015d864d5520cdf",
      "TESTER",
      "ACTIVE",
      "产品测试",
      "zh-CN",
      "Asia/Shanghai"
    );
    private final Map<String, AuthSessionRecord> sessionsById = new LinkedHashMap<>();
    private final Map<String, AuthAccountRecord> accountsById = new LinkedHashMap<>();

    private InMemoryAuthMapper() {
      accountsById.put(tester.id(), tester);
    }

    @Override
    public Optional<AuthAccountRecord> findAccountByEmail(String email) {
      return accountsById.values().stream().filter(account -> account.email().equals(email)).findFirst();
    }

    @Override
    public Optional<AuthAccountRecord> findAccountByEmailForUpdate(String email) {
      return findAccountByEmail(email);
    }

    @Override
    public Optional<AuthAccountRecord> findAccountById(String accountId) {
      return Optional.ofNullable(accountsById.get(accountId));
    }

    @Override
    public Optional<AuthAccountRecord> findAccountByIdForUpdate(String accountId) {
      return findAccountById(accountId);
    }

    @Override
    public int insertRegisteredAccount(AuthRegistrationInsert registration) {
      accountsById.put(registration.id(), new AuthAccountRecord(
        registration.id(),
        registration.email(),
        registration.nickname(),
        registration.passwordHash(),
        "USER",
        registration.status(),
        null,
        null,
        null
      ));
      return 1;
    }

    @Override
    public void insertRegisteredProfile(AuthRegistrationInsert registration) {
      AuthAccountRecord account = accountsById.get(registration.id());
      accountsById.put(registration.id(), new AuthAccountRecord(
        account.id(),
        account.email(),
        account.nickname(),
        account.passwordHash(),
        account.legacyRole(),
        account.status(),
        registration.nickname(),
        "zh-CN",
        "Asia/Shanghai"
      ));
    }

    @Override
    public void insertRegisteredAuthProvider(AuthRegistrationInsert registration) {
    }

    @Override
    public void assignRegisteredAccountRole(String accountId, Instant assignedAt) {
    }

    @Override
    public int assignRegisteredQuotaPlan(String accountId, Instant assignedAt) {
      return 1;
    }

    @Override
    public void assignRegisteredDefaultFeatures(String accountId, Instant assignedAt) {
    }

    @Override
    public void insertVerificationToken(AccountVerificationTokenInsert token) {
    }

    @Override
    public void insertVerificationMailDelivery(VerificationMailDeliveryInsert delivery) {
    }

    @Override
    public Optional<VerificationMailDeliveryRecord> findLatestVerificationMailDelivery(String accountId) {
      return Optional.empty();
    }

    @Override
    public boolean hasVerificationReconciliationRequired(String accountId) {
      return false;
    }

    @Override
    public List<VerificationMailDeliveryRecord> listVerificationMailDeliveries(String accountId) {
      return List.of();
    }

    @Override
    public Optional<VerificationMailReplacementCandidate> findVerificationMailReplacementCandidate(
      String deliveryId
    ) {
      return Optional.empty();
    }

    @Override
    public void insertAccountAudit(
      String id,
      String actorAccountId,
      String action,
      String targetAccountId,
      String requestId,
      String outcome,
      Instant createdAt
    ) {
    }

    @Override
    public int invalidateUnusedVerificationTokens(String accountId, Instant invalidatedAt) {
      return 0;
    }

    @Override
    public List<String> lockUnusedVerificationTokens(String accountId) {
      return List.of();
    }

    @Override
    public Optional<AccountVerificationTokenRecord> findVerificationTokenForUpdate(String tokenHash) {
      return Optional.empty();
    }

    @Override
    public void consumeVerificationToken(String id, Instant usedAt) {
    }

    @Override
    public void activateVerifiedAccount(String accountId, Instant verifiedAt) {
    }

    @Override
    public Optional<AuthSessionRecord> findSessionByAccessTokenHash(String sessionTokenHash) {
      return sessionsById.values().stream().filter(session -> session.sessionTokenHash().equals(sessionTokenHash)).findFirst();
    }

    @Override
    public Optional<AuthSessionRecord> findSessionByRefreshTokenHash(String refreshTokenHash) {
      return sessionsById.values().stream().filter(session -> session.refreshTokenHash().equals(refreshTokenHash)).findFirst();
    }

    @Override
    public Optional<AuthSessionRecord> findSessionByRefreshTokenHashForUpdate(String refreshTokenHash) {
      return findSessionByRefreshTokenHash(refreshTokenHash);
    }

    @Override
    public void insertSession(AuthSessionInsert session) {
      sessionsById.put(session.id(), new AuthSessionRecord(
        session.id(),
        session.accountId(),
        session.sessionTokenHash(),
        session.refreshTokenHash(),
        "ACTIVE",
        session.expiresAt(),
        session.accessTokenExpiresAt(),
        session.lastActiveAt(),
        session.stepUpAuthenticatedAt()
      ));
    }

    @Override
    public void rotateSession(AuthSessionRotate session) {
      AuthSessionRecord existing = sessionsById.get(session.id());
      sessionsById.put(session.id(), new AuthSessionRecord(
        session.id(),
        existing.accountId(),
        session.sessionTokenHash(),
        session.refreshTokenHash(),
        "ACTIVE",
        session.expiresAt(),
        session.accessTokenExpiresAt(),
        session.lastActiveAt(),
        existing.stepUpAuthenticatedAt()
      ));
    }

    @Override
    public void revokeSession(String id, Instant lastActiveAt) {
      AuthSessionRecord existing = sessionsById.get(id);
      sessionsById.put(id, new AuthSessionRecord(
        existing.id(),
        existing.accountId(),
        existing.sessionTokenHash(),
        existing.refreshTokenHash(),
        "REVOKED",
        existing.expiresAt(),
        existing.accessTokenExpiresAt(),
        lastActiveAt,
        existing.stepUpAuthenticatedAt()
      ));
    }

    @Override
    public void touchSession(String id, Instant lastActiveAt) {
      AuthSessionRecord existing = sessionsById.get(id);
      sessionsById.put(id, new AuthSessionRecord(
        existing.id(),
        existing.accountId(),
        existing.sessionTokenHash(),
        existing.refreshTokenHash(),
        existing.status(),
        existing.expiresAt(),
        existing.accessTokenExpiresAt(),
        lastActiveAt,
        existing.stepUpAuthenticatedAt()
      ));
    }

    @Override
    public List<String> findRoleCodesByAccountId(String accountId) {
      return "user-tester".equals(accountId) ? List.of("TESTER") : List.of("USER");
    }

    @Override
    public List<String> findPermissionCodesByAccountId(String accountId) {
      if (!"user-tester".equals(accountId)) {
        return List.of("account.profile.update", "auth.me.read", "quota.usage.read");
      }
      return List.of("account.profile.update", "adventure.read", "auth.me.read", "quota.usage.read");
    }

    @Override
    public List<FeatureFlagRecord> findFeatureFlagsByAccountId(String accountId) {
      if (!"user-tester".equals(accountId)) {
        return List.of(new FeatureFlagRecord("gameplay.core", true));
      }
      return List.of(
        new FeatureFlagRecord("gameplay.core", true),
        new FeatureFlagRecord("admin.portal", true),
        new FeatureFlagRecord("ops.console", true)
      );
    }

    @Override
    public Optional<QuotaPlanRecord> findCurrentQuotaByAccountId(String accountId, Instant evaluatedAt) {
      lastQuotaEvaluationAt = evaluatedAt;
      if (!"user-tester".equals(accountId)) {
        return Optional.of(new QuotaPlanRecord("quota-free-r1", "FREE", "基础免费版", 30, 60_000, 3, 5, false, false, Instant.parse("2026-01-01T00:00:00Z"), null));
      }
      return Optional.of(new QuotaPlanRecord("quota-tester-full-r1", "TESTER_FULL", "测试全量版", 999, 3_000_000, 99, 99, true, true, Instant.parse("2026-01-01T00:00:00Z"), null));
    }

    @Override
    public List<ClientMenuRecord> findVisibleMenus(String accountId) {
      return new ArrayList<>(List.of(
        new ClientMenuRecord("PLAYER_WEB", "account", "账号", "/account", "user", null, "PAGE", 20, "auth.me.read"),
        new ClientMenuRecord("ADMIN_CONSOLE", "adventures", "冒险观察", "/adventures", "book-open", null, "PAGE", 30, "adventure.read")
      ));
    }
  }
}
