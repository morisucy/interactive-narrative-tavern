package com.intavern.health;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.error.GlobalExceptionHandler;
import com.intavern.common.web.TraceIdFilter;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class HealthControllerTest {

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    ApiResponseFactory responses = new ApiResponseFactory(
      Clock.fixed(Instant.parse("2026-07-09T12:00:00Z"), ZoneOffset.UTC)
    );
    this.mockMvc = MockMvcBuilders
      .standaloneSetup(new HealthController(new FakeDependencyHealthService(), responses))
      .setControllerAdvice(new GlobalExceptionHandler(responses))
      .addFilters(new TraceIdFilter())
      .build();
  }

  @Test
  void healthReturnsEnvelope() throws Exception {
    mockMvc.perform(get("/api/health").header("X-Trace-Id", "health-trace"))
      .andExpect(status().isOk())
      .andExpect(header().string("X-Trace-Id", "health-trace"))
      .andExpect(jsonPath("$.code").value("SUCCESS"))
      .andExpect(jsonPath("$.data.status").value("ok"))
      .andExpect(jsonPath("$.data.service").value("interactive-narrative-tavern-java-api"))
      .andExpect(jsonPath("$.traceId").value("health-trace"));
  }

  @Test
  void readyReturnsDependencyMap() throws Exception {
    mockMvc.perform(get("/api/ready").header("X-Trace-Id", "ready-trace"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.code").value("SUCCESS"))
      .andExpect(jsonPath("$.data.status").value("ready"))
      .andExpect(jsonPath("$.data.database").value("connected"))
      .andExpect(jsonPath("$.data.redis").value("connected"))
      .andExpect(jsonPath("$.data.minio").value("connected"))
      .andExpect(jsonPath("$.traceId").value("ready-trace"));
  }

  private static class FakeDependencyHealthService extends DependencyHealthService {
    FakeDependencyHealthService() {
      super(null, null, null, null);
    }

    @Override
    public Map<String, Object> health() {
      return Map.of(
        "status", "ok",
        "service", "interactive-narrative-tavern-java-api"
      );
    }

    @Override
    public Map<String, Object> ready() {
      return Map.of(
        "status", "ready",
        "database", "connected",
        "redis", "connected",
        "minio", "connected"
      );
    }
  }
}
