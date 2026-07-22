package com.intavern.testconsole;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.error.GlobalExceptionHandler;
import com.intavern.common.web.TraceIdFilter;
import com.intavern.config.ControllableClock;
import com.intavern.generation.GenerationCancellation;
import com.intavern.generation.NarrativeModelClient.GenerationResponse;
import java.net.InetAddress;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class TestConsoleControllerTest {

  private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() throws Exception {
    Instant now = Instant.parse("2026-07-22T00:00:00Z");
    ControllableClock applicationClock = new ControllableClock(ZoneOffset.UTC);
    ModelEndpointPolicy endpointPolicy = new ModelEndpointPolicy(host -> new InetAddress[] {
      InetAddress.getByAddress(new byte[] { 8, 8, 8, 8 })
    });
    EphemeralProviderRegistry providers = new EphemeralProviderRegistry(() -> now, endpointPolicy);
    TestConsoleService service = new TestConsoleService(
      new TestScenarioRegistry(3600, () -> now, applicationClock, endpointPolicy),
      null,
      providers,
      new EphemeralProviderService(providers, new FakeEphemeralProviderTransport()),
      applicationClock
    );
    ApiResponseFactory responses = new ApiResponseFactory(Clock.fixed(now, ZoneOffset.UTC));
    mockMvc = MockMvcBuilders.standaloneSetup(new TestConsoleController(service, responses))
      .setControllerAdvice(new GlobalExceptionHandler(responses))
      .addFilters(new TraceIdFilter())
      .build();
  }

  @Test
  void replacementRequiresTheCurrentRevision() throws Exception {
    MvcResult created = mockMvc.perform(put("/api/v1/admin/test-console/ephemeral-provider")
        .contentType(MediaType.APPLICATION_JSON)
        .content(providerJson("owned-model", null)))
      .andExpect(status().isOk())
      .andReturn();
    String revisionId = OBJECT_MAPPER.readTree(created.getResponse().getContentAsString())
      .at("/data/revisionId")
      .asText();

    mockMvc.perform(put("/api/v1/admin/test-console/ephemeral-provider")
        .contentType(MediaType.APPLICATION_JSON)
        .content(providerJson("unowned-model", null)))
      .andExpect(status().isConflict())
      .andExpect(jsonPath("$.code").value("CONFLICT"));
    mockMvc.perform(put("/api/v1/admin/test-console/ephemeral-provider")
        .contentType(MediaType.APPLICATION_JSON)
        .content(providerJson("stale-model", "test-ephemeral-00000000-0000-0000-0000-000000000000")))
      .andExpect(status().isConflict())
      .andExpect(jsonPath("$.code").value("CONFLICT"));
    mockMvc.perform(get("/api/v1/admin/test-console"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.ephemeralProviders[0].revisionId").value(revisionId))
      .andExpect(jsonPath("$.data.ephemeralProviders[0].model").value("owned-model"));

    mockMvc.perform(put("/api/v1/admin/test-console/ephemeral-provider")
        .contentType(MediaType.APPLICATION_JSON)
        .content(providerJson("replacement-model", revisionId)))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.revisionId").value(org.hamcrest.Matchers.not(revisionId)))
      .andExpect(jsonPath("$.data.model").value("replacement-model"));
  }

  @Test
  void requestedRevisionsAreReturnedAndCannotBeReused() throws Exception {
    String initialRevisionId = "test-ephemeral-controller-initial";
    String replacementRevisionId = "test-ephemeral-controller-replacement";
    mockMvc.perform(put("/api/v1/admin/test-console/ephemeral-provider")
        .contentType(MediaType.APPLICATION_JSON)
        .content(providerJson("initial-model", null, initialRevisionId)))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.revisionId").value(initialRevisionId));
    mockMvc.perform(put("/api/v1/admin/test-console/ephemeral-provider")
        .contentType(MediaType.APPLICATION_JSON)
        .content(providerJson("replacement-model", initialRevisionId, replacementRevisionId)))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.revisionId").value(replacementRevisionId));
    mockMvc.perform(delete("/api/v1/admin/test-console/ephemeral-provider")
        .queryParam("scope", "owned-scope")
        .queryParam("revisionId", replacementRevisionId))
      .andExpect(status().isOk());

    mockMvc.perform(put("/api/v1/admin/test-console/ephemeral-provider")
        .contentType(MediaType.APPLICATION_JSON)
        .content(providerJson("reused-model", null, initialRevisionId)))
      .andExpect(status().isConflict())
      .andExpect(jsonPath("$.code").value("CONFLICT"));
  }

  @Test
  void replacementCannotReuseTheExpectedRevision() throws Exception {
    String revisionId = "test-ephemeral-controller-same";
    mockMvc.perform(put("/api/v1/admin/test-console/ephemeral-provider")
        .contentType(MediaType.APPLICATION_JSON)
        .content(providerJson("initial-model", null, revisionId)))
      .andExpect(status().isOk());

    mockMvc.perform(put("/api/v1/admin/test-console/ephemeral-provider")
        .contentType(MediaType.APPLICATION_JSON)
        .content(providerJson("replacement-model", revisionId, revisionId)))
      .andExpect(status().isConflict())
      .andExpect(jsonPath("$.code").value("CONFLICT"));
    mockMvc.perform(get("/api/v1/admin/test-console"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.ephemeralProviders[0].revisionId").value(revisionId))
      .andExpect(jsonPath("$.data.ephemeralProviders[0].model").value("initial-model"));
  }

  @Test
  void disableRequiresTheCurrentRevision() throws Exception {
    MvcResult created = mockMvc.perform(put("/api/v1/admin/test-console/ephemeral-provider")
        .contentType(MediaType.APPLICATION_JSON)
        .content(providerJson("owned-model", null)))
      .andExpect(status().isOk())
      .andReturn();
    String revisionId = OBJECT_MAPPER.readTree(created.getResponse().getContentAsString())
      .at("/data/revisionId")
      .asText();

    mockMvc.perform(delete("/api/v1/admin/test-console/ephemeral-provider")
        .queryParam("scope", "owned-scope")
        .queryParam("revisionId", "test-ephemeral-00000000-0000-0000-0000-000000000000"))
      .andExpect(status().isConflict())
      .andExpect(jsonPath("$.code").value("CONFLICT"));
    mockMvc.perform(get("/api/v1/admin/test-console"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.ephemeralProviders[0].revisionId").value(revisionId));

    mockMvc.perform(delete("/api/v1/admin/test-console/ephemeral-provider")
        .queryParam("scope", "owned-scope")
        .queryParam("revisionId", revisionId))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.disabled").value(true));
    mockMvc.perform(get("/api/v1/admin/test-console"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.ephemeralProviders").isEmpty());

    mockMvc.perform(delete("/api/v1/admin/test-console/ephemeral-provider")
        .queryParam("scope", "owned-scope")
        .queryParam("revisionId", revisionId))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.disabled").value(true));
  }

  @Test
  void disableWithoutARevisionIsRejectedWithoutRemovingTheProvider() throws Exception {
    MvcResult created = mockMvc.perform(put("/api/v1/admin/test-console/ephemeral-provider")
        .contentType(MediaType.APPLICATION_JSON)
        .content(providerJson("owned-model", null)))
      .andExpect(status().isOk())
      .andReturn();
    String revisionId = OBJECT_MAPPER.readTree(created.getResponse().getContentAsString())
      .at("/data/revisionId")
      .asText();

    mockMvc.perform(delete("/api/v1/admin/test-console/ephemeral-provider")
        .queryParam("scope", "owned-scope"))
      .andExpect(status().isBadRequest());
    mockMvc.perform(get("/api/v1/admin/test-console"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.ephemeralProviders[0].revisionId").value(revisionId));
  }

  private String providerJson(String model, String expectedRevisionId) throws Exception {
    return providerJson(model, expectedRevisionId, null);
  }

  private String providerJson(
    String model,
    String expectedRevisionId,
    String revisionId
  ) throws Exception {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("scope", "owned-scope");
    body.put("baseUrl", "https://provider.example/v1");
    body.put("model", model);
    body.put("apiKey", "test-key");
    body.put("ttlSeconds", 60);
    if (expectedRevisionId != null) {
      body.put("expectedRevisionId", expectedRevisionId);
    }
    if (revisionId != null) {
      body.put("revisionId", revisionId);
    }
    return OBJECT_MAPPER.writeValueAsString(body);
  }

  private static final class FakeEphemeralProviderTransport implements EphemeralProviderTransport {
    @Override
    public EphemeralProviderProbe probe(EphemeralModelProfile profile, char[] credential) {
      return new EphemeralProviderProbe(profile.revisionId(), profile.model(), 200, 1);
    }

    @Override
    public GenerationResponse generate(
      EphemeralModelProfile profile,
      char[] credential,
      String prompt,
      GenerationCancellation cancellation
    ) {
      return new GenerationResponse("{}", profile.model(), 0, 0);
    }
  }
}
