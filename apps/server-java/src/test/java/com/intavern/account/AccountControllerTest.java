package com.intavern.account;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.intavern.account.persistence.AccountMapper;
import com.intavern.account.persistence.AccountProfileRecord;
import com.intavern.account.persistence.UsageRecord;
import com.intavern.auth.model.AuthPayloads.AccountPayload;
import com.intavern.auth.model.AuthPayloads.CapabilitiesPayload;
import com.intavern.auth.model.AuthPayloads.ProfilePayload;
import com.intavern.auth.model.AuthPayloads.SessionPayload;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.error.GlobalExceptionHandler;
import com.intavern.common.web.TraceIdFilter;
import com.intavern.security.AuthenticatedPrincipal;
import com.intavern.security.CurrentUserContext;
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

class AccountControllerTest {

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    Clock clock = Clock.fixed(Instant.parse("2026-07-09T12:00:00Z"), ZoneOffset.UTC);
    ApiResponseFactory responses = new ApiResponseFactory(clock);
    AccountService accountService = new AccountService(new FakeAccountMapper(), clock);
    mockMvc = MockMvcBuilders
      .standaloneSetup(new AccountController(accountService, responses))
      .setControllerAdvice(new GlobalExceptionHandler(responses))
      .addFilters(new TraceIdFilter(), currentAccountFilter())
      .build();
  }

  @Test
  void currentAccountProfileUsesCanonicalMeRoute() throws Exception {
    mockMvc.perform(get("/api/v1/account/me"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.accountId").value("account-tester"))
      .andExpect(jsonPath("$.data.profile.displayName").value("产品测试"));

    mockMvc.perform(patch("/api/v1/account/me")
        .contentType(MediaType.APPLICATION_JSON)
        .content("""
          {"nickname":"tester-new","displayName":"新测试名","locale":"zh-CN","timezone":"Asia/Shanghai"}
          """))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.nickname").value("tester-new"))
      .andExpect(jsonPath("$.data.profile.displayName").value("新测试名"));
  }

  @Test
  void currentAccountUsageUsesCanonicalMeRoute() throws Exception {
    mockMvc.perform(get("/api/v1/account/me/usage"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.turnCount").value(2))
      .andExpect(jsonPath("$.data.date").value("2026-07-09"));
  }

  private Filter currentAccountFilter() {
    return (request, response, chain) -> {
      CurrentUserContext.set(new AuthenticatedPrincipal(
        "account-tester",
        new SessionPayload("auth-session", Instant.parse("2026-07-10T00:00:00Z"), Instant.parse("2026-07-09T00:00:00Z")),
        new AccountPayload("account-tester", "tester@example.com", "tester", "ACTIVE", new ProfilePayload("产品测试", "zh-CN", "Asia/Shanghai")),
        new CapabilitiesPayload(List.of("TESTER"), List.of("auth.me.read"), Map.of("gameplay.core", true), List.of("gameplay.core"), null, List.of())
      ));
      try {
        chain.doFilter(request, response);
      } finally {
        CurrentUserContext.clear();
      }
    };
  }

  private static final class FakeAccountMapper implements AccountMapper {

    private AccountProfileRecord profile = new AccountProfileRecord(
      "account-tester",
      "tester@example.com",
      "tester",
      "ACTIVE",
      "产品测试",
      "zh-CN",
      "Asia/Shanghai"
    );

    @Override
    public AccountProfileRecord findProfileByAccountId(String accountId) {
      return profile;
    }

    @Override
    public void updateAccountNickname(String accountId, String nickname, Instant updatedAt) {
      profile = new AccountProfileRecord(
        profile.accountId(),
        profile.email(),
        nickname,
        profile.status(),
        profile.displayName(),
        profile.locale(),
        profile.timezone()
      );
    }

    @Override
    public void upsertProfile(
      String accountId,
      String displayName,
      String locale,
      String timezone,
      Instant updatedAt
    ) {
      profile = new AccountProfileRecord(
        profile.accountId(),
        profile.email(),
        profile.nickname(),
        profile.status(),
        displayName,
        locale,
        timezone
      );
    }

    @Override
    public UsageRecord findTodayUsage(String accountId, LocalDate usageDate) {
      return new UsageRecord(2, 1200, 800, usageDate);
    }
  }
}
