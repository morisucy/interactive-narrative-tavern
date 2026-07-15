package com.intavern.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.intavern.auth.persistence.AdminMenuRecord;
import com.intavern.auth.persistence.AuthMapper;
import com.intavern.auth.persistence.AuthRegistrationInsert;
import com.intavern.auth.persistence.AuthSessionInsert;
import com.intavern.auth.persistence.AuthSessionRecord;
import com.intavern.auth.persistence.AuthSessionRotate;
import com.intavern.auth.persistence.AuthUserRecord;
import com.intavern.auth.persistence.FeatureFlagRecord;
import com.intavern.auth.persistence.QuotaPlanRecord;
import com.intavern.common.error.GlobalExceptionHandler;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.web.TraceIdFilter;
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
    AuthService authService = new AuthService(authMapper, new PasswordHasher(), new TokenService(), 86_400, 604_800, clock);
    mockMvc = MockMvcBuilders
      .standaloneSetup(new AuthController(authService, false, responses))
      .setControllerAdvice(new GlobalExceptionHandler(responses))
      .addFilters(new TraceIdFilter())
      .build();
  }

  @Test
  void loginMeRefreshAndLogoutUseStableFrontendPayload() throws Exception {
    MvcResult login = mockMvc.perform(post("/api/auth/login")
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
      .andExpect(jsonPath("$.data.user.userId").value("user-tester"))
      .andExpect(jsonPath("$.data.user.email").value("tester@example.com"))
      .andExpect(jsonPath("$.data.capabilities.roles[0]").value("TESTER"))
      .andExpect(jsonPath("$.data.capabilities.permissionCodes[0]").value("auth.me.read"))
      .andExpect(jsonPath("$.data.capabilities.featureFlags['gameplay.core']").value(true))
      .andExpect(jsonPath("$.data.capabilities.enabledFeatures[0]").value("admin.portal"))
      .andExpect(jsonPath("$.data.capabilities.currentQuota.planCode").value("TESTER_FULL"))
      .andExpect(jsonPath("$.data.capabilities.menus[0].code").value("dashboard"))
      .andReturn();
    assertThat(authMapper.lastQuotaEvaluationAt).isEqualTo(Instant.parse("2026-07-09T12:00:00Z"));

    JsonNode loginBody = objectMapper.readTree(login.getResponse().getContentAsString());
    String accessToken = loginBody.at("/data/accessToken").asText();
    String sessionId = loginBody.at("/data/session/sessionId").asText();
    String refreshToken = login.getResponse().getCookie("refresh_token").getValue();

    mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + accessToken))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.authenticated").value(true))
      .andExpect(jsonPath("$.data.session.sessionId").value(sessionId))
      .andExpect(jsonPath("$.data.user.userId").value("user-tester"))
      .andExpect(jsonPath("$.data.capabilities.permissionCodes[1]").value("game.play"));

    MvcResult refresh = mockMvc.perform(post("/api/auth/refresh").cookie(new jakarta.servlet.http.Cookie("refresh_token", refreshToken)))
      .andExpect(status().isOk())
      .andExpect(cookie().exists("refresh_token"))
      .andExpect(jsonPath("$.data.accessToken").isString())
      .andExpect(jsonPath("$.data.refreshToken").doesNotExist())
      .andReturn();

    JsonNode refreshBody = objectMapper.readTree(refresh.getResponse().getContentAsString());
    String rotatedAccessToken = refreshBody.at("/data/accessToken").asText();

    mockMvc.perform(post("/api/auth/logout").header("Authorization", "Bearer " + rotatedAccessToken))
      .andExpect(status().isOk())
      .andExpect(cookie().maxAge("refresh_token", 0))
      .andExpect(jsonPath("$.data.ok").value(true));

    mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + rotatedAccessToken))
      .andExpect(status().isUnauthorized())
      .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
  }

  @Test
  void registerCreatesUserAndIssuesSession() throws Exception {
    mockMvc.perform(post("/api/auth/register")
        .contentType(MediaType.APPLICATION_JSON)
        .content("""
          {"email":"new-user@example.com","password":"User123456!","nickname":"newbie"}
          """))
      .andExpect(status().isOk())
      .andExpect(cookie().exists("refresh_token"))
      .andExpect(jsonPath("$.data.accessToken").isString())
      .andExpect(jsonPath("$.data.user.email").value("new-user@example.com"))
      .andExpect(jsonPath("$.data.user.nickname").value("newbie"))
      .andExpect(jsonPath("$.data.user.role").value("USER"))
      .andExpect(jsonPath("$.data.capabilities.roles[0]").value("USER"))
      .andExpect(jsonPath("$.data.capabilities.currentQuota.planCode").value("FREE"));
  }

  private static final class InMemoryAuthMapper implements AuthMapper {
    private Instant lastQuotaEvaluationAt;

    private final AuthUserRecord tester = new AuthUserRecord(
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
    private final Map<String, AuthUserRecord> usersById = new LinkedHashMap<>();

    private InMemoryAuthMapper() {
      usersById.put(tester.id(), tester);
    }

    @Override
    public Optional<AuthUserRecord> findUserByEmail(String email) {
      return usersById.values().stream().filter(user -> user.email().equals(email)).findFirst();
    }

    @Override
    public Optional<AuthUserRecord> findUserById(String userId) {
      return Optional.ofNullable(usersById.get(userId));
    }

    @Override
    public void insertRegisteredUser(AuthRegistrationInsert registration) {
      usersById.put(registration.id(), new AuthUserRecord(
        registration.id(),
        registration.email(),
        registration.nickname(),
        registration.passwordHash(),
        "USER",
        "ACTIVE",
        null,
        null,
        null
      ));
    }

    @Override
    public void insertRegisteredProfile(AuthRegistrationInsert registration) {
      AuthUserRecord user = usersById.get(registration.id());
      usersById.put(registration.id(), new AuthUserRecord(
        user.id(),
        user.email(),
        user.nickname(),
        user.passwordHash(),
        user.role(),
        user.status(),
        registration.nickname(),
        "zh-CN",
        "Asia/Shanghai"
      ));
    }

    @Override
    public void insertRegisteredAuthProvider(AuthRegistrationInsert registration) {
    }

    @Override
    public void assignRegisteredUserRole(String userId, Instant assignedAt) {
    }

    @Override
    public void assignRegisteredUserQuota(String userId, Instant assignedAt) {
    }

    @Override
    public void assignRegisteredQuotaPlan(String userId, Instant assignedAt) {
    }

    @Override
    public void assignRegisteredDefaultFeatures(String userId, Instant assignedAt) {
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
    public void insertSession(AuthSessionInsert session) {
      sessionsById.put(session.id(), new AuthSessionRecord(
        session.id(),
        session.userId(),
        session.sessionTokenHash(),
        session.refreshTokenHash(),
        "ACTIVE",
        session.expiresAt(),
        session.accessTokenExpiresAt(),
        session.lastActiveAt()
      ));
    }

    @Override
    public void rotateSession(AuthSessionRotate session) {
      AuthSessionRecord existing = sessionsById.get(session.id());
      sessionsById.put(session.id(), new AuthSessionRecord(
        session.id(),
        existing.userId(),
        session.sessionTokenHash(),
        session.refreshTokenHash(),
        "ACTIVE",
        session.expiresAt(),
        session.accessTokenExpiresAt(),
        session.lastActiveAt()
      ));
    }

    @Override
    public void revokeSession(String id, Instant lastActiveAt) {
      AuthSessionRecord existing = sessionsById.get(id);
      sessionsById.put(id, new AuthSessionRecord(
        existing.id(),
        existing.userId(),
        existing.sessionTokenHash(),
        existing.refreshTokenHash(),
        "REVOKED",
        existing.expiresAt(),
        existing.accessTokenExpiresAt(),
        lastActiveAt
      ));
    }

    @Override
    public void touchSession(String id, Instant lastActiveAt) {
      AuthSessionRecord existing = sessionsById.get(id);
      sessionsById.put(id, new AuthSessionRecord(
        existing.id(),
        existing.userId(),
        existing.sessionTokenHash(),
        existing.refreshTokenHash(),
        existing.status(),
        existing.expiresAt(),
        existing.accessTokenExpiresAt(),
        lastActiveAt
      ));
    }

    @Override
    public List<String> findRoleCodesByUserId(String userId) {
      return "user-tester".equals(userId) ? List.of("TESTER") : List.of("USER");
    }

    @Override
    public List<String> findPermissionCodesByUserId(String userId) {
      if (!"user-tester".equals(userId)) {
        return List.of("auth.me.read", "game.play", "game.session.read", "world.read");
      }
      return List.of("auth.me.read", "game.play", "game.session.read", "ops.console.read", "release.read", "world.read");
    }

    @Override
    public List<FeatureFlagRecord> findFeatureFlagsByUserId(String userId) {
      if (!"user-tester".equals(userId)) {
        return List.of(new FeatureFlagRecord("gameplay.core", true));
      }
      return List.of(
        new FeatureFlagRecord("gameplay.core", true),
        new FeatureFlagRecord("admin.portal", true),
        new FeatureFlagRecord("ops.console", true)
      );
    }

    @Override
    public Optional<QuotaPlanRecord> findCurrentQuotaByUserId(String userId, Instant evaluatedAt) {
      lastQuotaEvaluationAt = evaluatedAt;
      if (!"user-tester".equals(userId)) {
        return Optional.of(new QuotaPlanRecord("FREE", "基础免费版", 30, 60_000, 3, 5, false, false, Instant.parse("2026-01-01T00:00:00Z"), null));
      }
      return Optional.of(new QuotaPlanRecord("TESTER_FULL", "测试全量版", 999, 3_000_000, 99, 99, true, true, Instant.parse("2026-01-01T00:00:00Z"), null));
    }

    @Override
    public List<AdminMenuRecord> findVisibleMenus() {
      return new ArrayList<>(List.of(
        new AdminMenuRecord("dashboard", "总览", "/admin", "layout-dashboard", null, "PAGE", 1, "ops.console.read"),
        new AdminMenuRecord("releases", "版本记录", "/admin/ops/releases", "git-branch", null, "PAGE", 42, "release.read")
      ));
    }
  }
}
