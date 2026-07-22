package com.intavern.health;

import static org.hamcrest.Matchers.emptyOrNullString;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.SerializationFeature;
import com.intavern.auth.MailCapabilityHealth;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.error.GlobalExceptionHandler;
import com.intavern.common.web.TraceIdFilter;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class HealthControllerTest {

  private static final String SERVICE = "interactive-narrative-tavern-java-api";
  private static final Instant OBSERVED_AT = Instant.parse("2026-07-09T11:59:30Z");

  @Test
  void healthIsPureLivenessAndKeepsTheP0SmokeServiceField() throws Exception {
    FixedDependencyHealthService health = new FixedDependencyHealthService(
      new HealthPayloads.Liveness("UP", SERVICE),
      null
    );

    mockMvc(health).perform(get("/api/health").header("X-Trace-Id", "health-trace"))
      .andExpect(status().isOk())
      .andExpect(header().string("X-Trace-Id", "health-trace"))
      .andExpect(jsonPath("$.code").value("SUCCESS"))
      .andExpect(jsonPath("$.message").value("success"))
      .andExpect(jsonPath("$.data.status").value("UP"))
      .andExpect(jsonPath("$.data.service").value(SERVICE))
      .andExpect(jsonPath("$.data.database").doesNotExist())
      .andExpect(jsonPath("$.data.redis").doesNotExist())
      .andExpect(jsonPath("$.data.minio").doesNotExist())
      .andExpect(jsonPath("$.data.mail").doesNotExist())
      .andExpect(jsonPath("$.traceId").value("health-trace"))
      .andExpect(jsonPath("$.timestamp").value(greaterThan(0L)));
  }

  @Test
  void readyStaysReadyWhenOnlyOptionalCapabilitiesAreDownOrDegraded() throws Exception {
    HealthPayloads.Readiness readiness = new HealthPayloads.Readiness(
      "READY",
      SERVICE,
      new HealthPayloads.Dependency("UP", null),
      new HealthPayloads.Dependency("DOWN", "CONNECTION_FAILED"),
      new HealthPayloads.Dependency("DOWN", "CONNECTION_FAILED"),
      new MailCapabilityHealth.MailHealthSnapshot(
        MailCapabilityHealth.Status.DEGRADED,
        MailCapabilityHealth.Reason.DELIVERY_FAILED,
        OBSERVED_AT
      )
    );

    mockMvc(new FixedDependencyHealthService(null, readiness))
      .perform(get("/api/ready").header("X-Trace-Id", "ready-trace"))
      .andExpect(status().isOk())
      .andExpect(header().string("X-Trace-Id", "ready-trace"))
      .andExpect(jsonPath("$.code").value("SUCCESS"))
      .andExpect(jsonPath("$.data.status").value("READY"))
      .andExpect(jsonPath("$.data.service").value(SERVICE))
      .andExpect(jsonPath("$.data.database.status").value("UP"))
      .andExpect(jsonPath("$.data.redis.status").value("DOWN"))
      .andExpect(jsonPath("$.data.redis.reasonCode").value("CONNECTION_FAILED"))
      .andExpect(jsonPath("$.data.minio.status").value("DOWN"))
      .andExpect(jsonPath("$.data.minio.reasonCode").value("CONNECTION_FAILED"))
      .andExpect(jsonPath("$.data.mail.status").value("DEGRADED"))
      .andExpect(jsonPath("$.data.mail.reason").value("DELIVERY_FAILED"))
      .andExpect(jsonPath("$.data.mail.observedAt").value("2026-07-09T11:59:30Z"))
      .andExpect(jsonPath("$.traceId").value("ready-trace"));
  }

  @Test
  void readyReturnsStandardApiResponseWith503WhenDatabaseIsDown() throws Exception {
    HealthPayloads.Readiness readiness = new HealthPayloads.Readiness(
      "NOT_READY",
      SERVICE,
      new HealthPayloads.Dependency("DOWN", "CONNECTION_FAILED"),
      new HealthPayloads.Dependency("UNKNOWN", "NOT_OBSERVED"),
      new HealthPayloads.Dependency("UNKNOWN", "NOT_OBSERVED"),
      new MailCapabilityHealth.MailHealthSnapshot(
        MailCapabilityHealth.Status.UNKNOWN,
        MailCapabilityHealth.Reason.NOT_OBSERVED,
        OBSERVED_AT
      )
    );

    mockMvc(new FixedDependencyHealthService(null, readiness))
      .perform(get("/api/ready").header("X-Trace-Id", "not-ready-trace"))
      .andExpect(status().isServiceUnavailable())
      .andExpect(header().string("X-Trace-Id", "not-ready-trace"))
      .andExpect(jsonPath("$.code").value("NOT_READY"))
      .andExpect(jsonPath("$.message").value(not(emptyOrNullString())))
      .andExpect(jsonPath("$.data.status").value("NOT_READY"))
      .andExpect(jsonPath("$.data.service").value(SERVICE))
      .andExpect(jsonPath("$.data.database.status").value("DOWN"))
      .andExpect(jsonPath("$.data.database.reasonCode").value("CONNECTION_FAILED"))
      .andExpect(jsonPath("$.data.redis.status").value("UNKNOWN"))
      .andExpect(jsonPath("$.data.minio.status").value("UNKNOWN"))
      .andExpect(jsonPath("$.data.mail.status").value("UNKNOWN"))
      .andExpect(jsonPath("$.traceId").value("not-ready-trace"))
      .andExpect(jsonPath("$.timestamp").value(greaterThan(0L)));
  }

  private MockMvc mockMvc(DependencyHealthService health) {
    ApiResponseFactory responses = new ApiResponseFactory(
      Clock.fixed(Instant.parse("2026-07-09T12:00:00Z"), ZoneOffset.UTC)
    );
    return MockMvcBuilders
      .standaloneSetup(new HealthController(health, responses))
      .setControllerAdvice(new GlobalExceptionHandler(responses))
      .setMessageConverters(new MappingJackson2HttpMessageConverter(
        Jackson2ObjectMapperBuilder.json()
          .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
          .build()
      ))
      .addFilters(new TraceIdFilter())
      .build();
  }

  private static final class FixedDependencyHealthService extends DependencyHealthService {

    private final HealthPayloads.Liveness liveness;
    private final HealthPayloads.Readiness readiness;

    private FixedDependencyHealthService(
      HealthPayloads.Liveness liveness,
      HealthPayloads.Readiness readiness
    ) {
      super(null, null);
      this.liveness = liveness;
      this.readiness = readiness;
    }

    @Override
    public HealthPayloads.Liveness liveness() {
      return liveness;
    }

    @Override
    public HealthPayloads.Readiness readiness() {
      return readiness;
    }
  }
}
