package com.intavern.world;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.intavern.auth.model.AuthPayloads.AccountPayload;
import com.intavern.auth.model.AuthPayloads.CapabilitiesPayload;
import com.intavern.auth.model.AuthPayloads.ProfilePayload;
import com.intavern.auth.model.AuthPayloads.QuotaPayload;
import com.intavern.auth.model.AuthPayloads.SessionPayload;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.error.GlobalExceptionHandler;
import com.intavern.common.web.TraceIdFilter;
import com.intavern.security.AuthenticatedPrincipal;
import com.intavern.security.CurrentUserContext;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class WorldControllerTest {

  private MockMvc mockMvc;
  private WorldService worlds;

  @BeforeEach
  void setUp() {
    worlds = mock(WorldService.class);
    ApiResponseFactory responses = new ApiResponseFactory(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
    mockMvc = MockMvcBuilders.standaloneSetup(new WorldController(worlds, responses))
      .setControllerAdvice(new GlobalExceptionHandler(responses))
      .addFilters(new TraceIdFilter(), (request, response, chain) -> {
        CurrentUserContext.set(principal());
        try {
          chain.doFilter(request, response);
        } finally {
          CurrentUserContext.clear();
        }
      })
      .build();
  }

  @Test
  void listsPrivateRevisionsThroughTheDedicatedRoute() throws Exception {
    when(worlds.list(any())).thenReturn(List.of());

    mockMvc.perform(get("/api/v1/worlds/private"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data").isArray())
      .andExpect(jsonPath("$.data").isEmpty());
  }

  @Test
  void structuredEntryUsesJsonManifestContract() throws Exception {
    WorldPayloads.PrivateWorldRevisionPayload payload = new WorldPayloads.PrivateWorldRevisionPayload(
      "world-1", "revision-1", "CUSTOM_ONE", "自定义世界", 1, "ACTIVE", "PASSED", List.of(),
      new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode(),
      "PRIVATE", null, null, null, null, Instant.EPOCH
    );
    when(worlds.createFromStructured(any(), any())).thenReturn(payload);

    mockMvc.perform(post("/api/v1/worlds/private")
        .contentType("application/json")
        .content("{\"commandId\":\"command-1\",\"manifest\":{\"worldName\":\"自定义世界\"}}"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.worldRevisionId").value("revision-1"));
  }

  private static AuthenticatedPrincipal principal() {
    QuotaPayload quota = new QuotaPayload(
      "quota", "TESTER_FULL", "Tester", 99, 9999, 99, 99, true, true,
      Instant.EPOCH, null, List.of()
    );
    return new AuthenticatedPrincipal(
      "account-1", new SessionPayload("session", Instant.MAX, Instant.EPOCH),
      new AccountPayload("account-1", "tester@example.com", "tester", "ACTIVE", new ProfilePayload("Tester", "zh-CN", "UTC")),
      new CapabilitiesPayload(List.of("USER"), List.of("world.private.manage"), Map.of("gameplay.custom-world", true),
        List.of("gameplay.custom-world"), quota, List.of())
    );
  }
}
