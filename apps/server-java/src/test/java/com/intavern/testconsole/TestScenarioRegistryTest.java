package com.intavern.testconsole;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.intavern.config.ControllableClock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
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

  @Test
  void mailFailureScenariosAreMutuallyExclusiveWithinOneScope() {
    TestScenarioRegistry registry = new TestScenarioRegistry(
      300,
      Instant::now,
      new ControllableClock(ZoneOffset.UTC)
    );

    registry.activate(TestScenarioCode.MAIL_TRANSIENT_FAILURE, "account:account-1", 60, Map.of());
    registry.activate(TestScenarioCode.MAIL_PERMANENT_FAILURE, "account:account-1", 60, Map.of());
    registry.activate(TestScenarioCode.MAIL_INDETERMINATE, "account:account-2", 60, Map.of());

    assertThat(registry.active())
      .extracting(TestScenarioActivation::code)
      .containsExactlyInAnyOrder(
        TestScenarioCode.MAIL_PERMANENT_FAILURE,
        TestScenarioCode.MAIL_INDETERMINATE
      );
    assertThat(registry.catalog().stream()
      .filter(definition -> definition.code().isMailFailureScenario())
      .toList())
      .hasSize(3)
      .allSatisfy(definition -> {
        assertThat(definition.category()).isEqualTo("Mail");
        assertThat(definition.parameters()).isEmpty();
      });
  }

  @Test
  void mailFailureScenariosAcceptOnlyGlobalOrOneAccountScope() {
    TestScenarioRegistry registry = new TestScenarioRegistry(
      300,
      Instant::now,
      new ControllableClock(ZoneOffset.UTC)
    );

    for (String valid : List.of("global", "account:fixture-user-1", "account:123_ABC")) {
      registry.activate(TestScenarioCode.MAIL_TRANSIENT_FAILURE, valid, 60, Map.of());
    }
    for (String invalid : List.of("account:", "account:nested:value", "adventure:one", "global:one")) {
      assertThatThrownBy(() -> registry.activate(
        TestScenarioCode.MAIL_TRANSIENT_FAILURE,
        invalid,
        60,
        Map.of()
      )).isInstanceOf(IllegalArgumentException.class);
    }
    assertThatThrownBy(() -> registry.activate(
      TestScenarioCode.MAIL_TRANSIENT_FAILURE,
      "global",
      60,
      Map.of("failure", "arbitrary")
    )).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void mailFailureConsumptionPrefersExactScopeAndFallsBackToGlobalOnce() {
    TestScenarioRegistry registry = new TestScenarioRegistry(
      300,
      Instant::now,
      new ControllableClock(ZoneOffset.UTC)
    );
    registry.activate(TestScenarioCode.MAIL_TRANSIENT_FAILURE, "global", 60, Map.of());
    registry.activate(TestScenarioCode.MAIL_PERMANENT_FAILURE, "account:account-1", 60, Map.of());

    assertThat(registry.consumeMailFailureActivation("account:account-1").code())
      .isEqualTo(TestScenarioCode.MAIL_PERMANENT_FAILURE);
    assertThat(registry.consumeMailFailureActivation("account:account-1").code())
      .isEqualTo(TestScenarioCode.MAIL_TRANSIENT_FAILURE);
    assertThat(registry.consumeMailFailureActivation("account:account-1")).isNull();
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
