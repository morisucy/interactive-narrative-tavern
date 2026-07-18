package com.intavern.testconsole;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.intavern.common.error.BusinessException;
import com.intavern.config.ControllableClock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TestConsoleServiceTest {

  @Test
  void appliesFixtureAsAOneShotCommandWithoutCreatingAnActiveScenario() {
    TestScenarioRegistry scenarios = new TestScenarioRegistry(
      3600,
      Instant::now,
      new ControllableClock(ZoneOffset.UTC)
    );
    TestFixtureService fixtures = mock(TestFixtureService.class);
    TestFixtureService.FixtureResult expected = new TestFixtureService.FixtureResult("M1_CLEAN", 0, 3);
    when(fixtures.applyM1Clean()).thenReturn(expected);
    TestConsoleService service = service(scenarios, fixtures);

    assertThat(service.applyFixture(TestFixtureCode.M1_CLEAN)).isEqualTo(expected);
    assertThat(scenarios.active()).isEmpty();
    verify(fixtures).applyM1Clean();
  }

  @Test
  void invalidScenarioActivationDoesNotMutateFixtureData() {
    TestScenarioRegistry scenarios = new TestScenarioRegistry(
      3600,
      Instant::now,
      new ControllableClock(ZoneOffset.UTC)
    );
    TestFixtureService fixtures = mock(TestFixtureService.class);
    TestConsoleService service = service(scenarios, fixtures);

    assertThatThrownBy(() -> service.activate(
      TestScenarioCode.EMAIL_VERIFICATION_BYPASS,
      "account:one",
      60,
      Map.of()
    )).isInstanceOf(BusinessException.class);

    verifyNoInteractions(fixtures);
  }

  @Test
  void dispatchesTheAtomicActiveFixtureThroughTheFixtureService() {
    TestScenarioRegistry scenarios = new TestScenarioRegistry(
      3600,
      Instant::now,
      new ControllableClock(ZoneOffset.UTC)
    );
    TestFixtureService fixtures = mock(TestFixtureService.class);
    TestFixtureService.FixtureResult expected = new TestFixtureService.FixtureResult("M1_ACTIVE", 3, 0);
    when(fixtures.applyM1Active()).thenReturn(expected);
    TestConsoleService service = service(scenarios, fixtures);

    assertThat(service.applyFixture(TestFixtureCode.M1_ACTIVE)).isEqualTo(expected);
    verify(fixtures).applyM1Active();
    assertThat(scenarios.active()).isEmpty();
  }

  private TestConsoleService service(TestScenarioRegistry scenarios, TestFixtureService fixtures) {
    return new TestConsoleService(
      scenarios,
      fixtures,
      mock(EphemeralProviderRegistry.class),
      mock(EphemeralProviderService.class),
      new ControllableClock(ZoneOffset.UTC)
    );
  }
}
