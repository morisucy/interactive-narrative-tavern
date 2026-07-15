package com.intavern.common.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class ApiResponseFactoryTest {

  @Test
  void responseTimestampUsesTheApplicationClock() {
    Clock clock = Clock.fixed(Instant.parse("2026-07-09T12:00:00Z"), ZoneOffset.UTC);
    ApiResponseFactory responses = new ApiResponseFactory(clock);

    assertThat(responses.ok("payload", "trace-1").timestamp()).isEqualTo(1_783_598_400_000L);
    assertThat(responses.failure("FAILED", "failed", "trace-2").timestamp()).isEqualTo(1_783_598_400_000L);
  }
}
