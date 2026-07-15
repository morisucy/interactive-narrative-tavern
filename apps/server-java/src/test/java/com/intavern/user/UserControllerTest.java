package com.intavern.user;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.intavern.auth.model.AuthPayloads.CapabilitiesPayload;
import com.intavern.auth.model.AuthPayloads.ProfilePayload;
import com.intavern.auth.model.AuthPayloads.SessionPayload;
import com.intavern.auth.model.AuthPayloads.UserPayload;
import com.intavern.common.error.GlobalExceptionHandler;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.web.TraceIdFilter;
import com.intavern.security.AuthenticatedPrincipal;
import com.intavern.security.CurrentUserContext;
import com.intavern.user.persistence.SaveSummaryRecord;
import com.intavern.user.persistence.UsageRecord;
import com.intavern.user.persistence.UserMapper;
import com.intavern.user.persistence.UserProfileRecord;
import jakarta.servlet.Filter;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class UserControllerTest {

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    Clock clock = Clock.fixed(Instant.parse("2026-07-09T12:00:00Z"), ZoneOffset.UTC);
    ApiResponseFactory responses = new ApiResponseFactory(clock);
    UserService userService = new UserService(new FakeUserMapper(), clock);
    mockMvc = MockMvcBuilders
      .standaloneSetup(new UserController(userService, responses))
      .setControllerAdvice(new GlobalExceptionHandler(responses))
      .addFilters(new TraceIdFilter(), currentUserFilter("user-tester", "TESTER"))
      .build();
  }

  @Test
  void meAndProfileUpdateReturnPersistedUserShape() throws Exception {
    mockMvc.perform(get("/api/users/me"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.userId").value("user-tester"))
      .andExpect(jsonPath("$.data.email").value("tester@example.com"))
      .andExpect(jsonPath("$.data.profile.displayName").value("产品测试"));

    mockMvc.perform(patch("/api/users/me")
        .contentType(MediaType.APPLICATION_JSON)
        .content("""
          {"nickname":"tester-new","displayName":"新测试名","locale":"zh-CN","timezone":"Asia/Shanghai"}
          """))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.nickname").value("tester-new"))
      .andExpect(jsonPath("$.data.profile.displayName").value("新测试名"));
  }

  @Test
  void usageAndOwnSavesWorkButOtherUserSavesAreForbidden() throws Exception {
    mockMvc.perform(get("/api/users/me/usage"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.turnCount").value(2))
      .andExpect(jsonPath("$.data.date").value("2026-07-09"));

    mockMvc.perform(get("/api/users/user-tester/saves?page=1&limit=20"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.items[0].sessionId").value("session-1"))
      .andExpect(jsonPath("$.data.items[0].characterName").value("艾琳"))
      .andExpect(jsonPath("$.data.total").value(1))
      .andExpect(jsonPath("$.data.page").value(1))
      .andExpect(jsonPath("$.data.limit").value(20));

    mockMvc.perform(get("/api/users/user-other/saves"))
      .andExpect(status().isForbidden())
      .andExpect(jsonPath("$.code").value("FORBIDDEN"));
  }

  private Filter currentUserFilter(String userId, String role) {
    return (request, response, chain) -> {
      CurrentUserContext.set(new AuthenticatedPrincipal(
        userId,
        new SessionPayload("session", Instant.parse("2026-07-10T00:00:00Z"), Instant.parse("2026-07-09T00:00:00Z")),
        new UserPayload(userId, "tester@example.com", "tester", role, "ACTIVE", new ProfilePayload("产品测试", "zh-CN", "Asia/Shanghai")),
        new CapabilitiesPayload(List.of(role), List.of("auth.me.read", "game.play"), Map.of("gameplay.core", true), List.of("gameplay.core"), null, List.of())
      ));
      try {
        chain.doFilter(request, response);
      } finally {
        CurrentUserContext.clear();
      }
    };
  }

  private static final class FakeUserMapper implements UserMapper {

    private UserProfileRecord profile = new UserProfileRecord("user-tester", "tester@example.com", "tester", "TESTER", "ACTIVE", "产品测试", "zh-CN", "Asia/Shanghai");

    @Override
    public UserProfileRecord findProfileByUserId(String userId) {
      return profile;
    }

    @Override
    public void updateUserNickname(String userId, String nickname, Instant updatedAt) {
      profile = new UserProfileRecord(profile.userId(), profile.email(), nickname, profile.role(), profile.status(), profile.displayName(), profile.locale(), profile.timezone());
    }

    @Override
    public void upsertProfile(String userId, String displayName, String locale, String timezone, Instant updatedAt) {
      profile = new UserProfileRecord(profile.userId(), profile.email(), profile.nickname(), profile.role(), profile.status(), displayName, locale, timezone);
    }

    @Override
    public UsageRecord findTodayUsage(String userId, LocalDate usageDate) {
      return new UsageRecord(2, 1200, 800, usageDate);
    }

    @Override
    public long countSaves(String userId) {
      return 1;
    }

    @Override
    public List<SaveSummaryRecord> listSaves(String userId, int limit, int offset) {
      return List.of(new SaveSummaryRecord(
        "session-1",
        "character-1",
        "艾琳",
        "剑士",
        "北境旅人",
        "24",
        "女",
        "谨慎",
        "霜港",
        "荒原",
        "FANTASY",
        Instant.parse("2026-07-09T00:00:00Z"),
        3,
        false,
        null,
        null,
        null,
        "[]",
        "[]",
        "[\"洞察\"]",
        null
      ));
    }
  }
}
