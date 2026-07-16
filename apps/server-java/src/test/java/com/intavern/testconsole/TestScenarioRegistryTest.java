package com.intavern.testconsole;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.intavern.config.ControllableClock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TestScenarioRegistryTest {

  @Test
  void activatesNamedScopedExpiringScenarios() {
    MutableSystemTime systemTime = new MutableSystemTime(Instant.parse("2026-07-16T00:00:00Z"));
    TestScenarioRegistry registry = new TestScenarioRegistry(
      3600,
      systemTime,
      new ControllableClock(ZoneOffset.UTC)
    );

    TestScenarioActivation activation = registry.activate(
      TestScenarioCode.FAKE_LLM_SUCCESS,
      "adventure:demo",
      60,
      Map.of()
    );

    assertThat(activation.code()).isEqualTo(TestScenarioCode.FAKE_LLM_SUCCESS);
    assertThat(registry.isActive(TestScenarioCode.FAKE_LLM_SUCCESS, "adventure:demo")).isTrue();
    assertThat(registry.isActive(TestScenarioCode.FAKE_LLM_SUCCESS, "adventure:other")).isFalse();

    systemTime.advance(Duration.ofSeconds(61));
    assertThat(registry.isActive(TestScenarioCode.FAKE_LLM_SUCCESS, "adventure:demo")).isFalse();
    assertThat(registry.active()).isEmpty();
  }

  @Test
  void controlledClockResetsWhenItsScenarioExpires() {
    MutableSystemTime systemTime = new MutableSystemTime(Instant.parse("2026-07-16T00:00:00Z"));
    ControllableClock applicationClock = new ControllableClock(ZoneOffset.UTC);
    TestScenarioRegistry registry = new TestScenarioRegistry(3600, systemTime, applicationClock);

    registry.activate(
      TestScenarioCode.CLOCK_FIXED,
      "global",
      30,
      Map.of("instant", "2030-01-02T03:04:05Z")
    );
    assertThat(applicationClock.instant()).isEqualTo(Instant.parse("2030-01-02T03:04:05Z"));

    systemTime.advance(Duration.ofSeconds(31));
    registry.active();
    assertThat(applicationClock.isControlled()).isFalse();
  }

  @Test
  void rejectsUnknownParametersAndUnboundedTtl() {
    TestScenarioRegistry registry = new TestScenarioRegistry(
      300,
      Instant::now,
      new ControllableClock(ZoneOffset.UTC)
    );

    assertThatThrownBy(() -> registry.activate(
      TestScenarioCode.FAKE_LLM_FAILURE,
      "global",
      301,
      Map.of()
    )).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> registry.activate(
      TestScenarioCode.FAKE_LLM_FAILURE,
      "global",
      30,
      Map.of("message", "arbitrary")
    )).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> registry.activate(
      TestScenarioCode.EMAIL_VERIFICATION_BYPASS,
      "account:one",
      30,
      Map.of()
    )).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void exactFakeModelScopeOverridesTheGlobalScenario() {
    TestScenarioRegistry registry = new TestScenarioRegistry(
      300,
      Instant::now,
      new ControllableClock(ZoneOffset.UTC)
    );
    registry.activate(TestScenarioCode.FAKE_LLM_FAILURE, "global", 60, Map.of());
    registry.activate(TestScenarioCode.FAKE_LLM_SUCCESS, "attempt:opening", 60, Map.of());

    assertThat(registry.activeFakeModelScenario("attempt:opening").code())
      .isEqualTo(TestScenarioCode.FAKE_LLM_SUCCESS);
    assertThat(registry.activeFakeModelScenario("attempt:other").code())
      .isEqualTo(TestScenarioCode.FAKE_LLM_FAILURE);
  }

  private static final class MutableSystemTime implements SystemTimeSource {
    private Instant now;

    private MutableSystemTime(Instant now) {
      this.now = now;
    }

    @Override
    public Instant instant() {
      return now;
    }

    private void advance(Duration duration) {
      now = now.plus(duration);
    }
  }
}
