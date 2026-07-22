package com.intavern.testconsole;

import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.config.ControllableClock;
import com.intavern.testconsole.TestFixtureService.FixtureResult;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class TestConsoleService {

  private final TestScenarioRegistry scenarios;
  private final TestFixtureService fixtures;
  private final EphemeralProviderRegistry ephemeralProvider;
  private final EphemeralProviderService ephemeralProviderService;
  private final ControllableClock applicationClock;

  public TestConsoleService(
    TestScenarioRegistry scenarios,
    TestFixtureService fixtures,
    EphemeralProviderRegistry ephemeralProvider,
    EphemeralProviderService ephemeralProviderService,
    ControllableClock applicationClock
  ) {
    this.scenarios = scenarios;
    this.fixtures = fixtures;
    this.ephemeralProvider = ephemeralProvider;
    this.ephemeralProviderService = ephemeralProviderService;
    this.applicationClock = applicationClock;
  }

  public TestConsoleStatus status() {
    return new TestConsoleStatus(
      scenarios.catalog(),
      List.of(TestFixtureCode.values()),
      scenarios.active(),
      ephemeralProvider.snapshots(),
      applicationClock.isControlled()
    );
  }

  public TestScenarioActivation activate(
    TestScenarioCode code,
    String scope,
    long ttlSeconds,
    Map<String, String> parameters
  ) {
    try {
      return scenarios.activate(code, scope, ttlSeconds, parameters);
    } catch (IllegalArgumentException exception) {
      throw new BusinessException(ErrorCode.BAD_REQUEST);
    }
  }

  public FixtureResult applyFixture(TestFixtureCode code) {
    return switch (code) {
      case M1_CLEAN -> fixtures.applyM1Clean();
      case M1_ACTIVE -> fixtures.applyM1Active();
    };
  }

  public void deactivate(TestScenarioCode code, String scope) {
    if (!scenarios.deactivate(code, scope)) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
  }

  public EphemeralModelProfile configureProvider(
    String scope,
    String baseUrl,
    String model,
    String apiKey,
    long ttlSeconds,
    String expectedRevisionId,
    String revisionId
  ) {
    char[] credential = apiKey.toCharArray();
    try {
      return ephemeralProvider.configure(
        scope,
        baseUrl,
        model,
        credential,
        ttlSeconds,
        expectedRevisionId,
        revisionId
      );
    } catch (EphemeralProviderRegistry.RevisionConflictException exception) {
      throw new BusinessException(ErrorCode.CONFLICT);
    } catch (IllegalArgumentException exception) {
      throw new BusinessException(ErrorCode.BAD_REQUEST);
    } finally {
      Arrays.fill(credential, '\0');
    }
  }

  public void disableProvider(String scope, String revisionId) {
    boolean disabled;
    try {
      disabled = ephemeralProvider.disable(scope, revisionId);
    } catch (EphemeralProviderRegistry.RevisionConflictException exception) {
      throw new BusinessException(ErrorCode.CONFLICT);
    } catch (IllegalArgumentException exception) {
      throw new BusinessException(ErrorCode.BAD_REQUEST);
    }
    if (!disabled) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
  }

  public EphemeralProviderProbe probeProvider(String scope) {
    return ephemeralProviderService.probe(scope);
  }

  public record TestConsoleStatus(
    List<TestScenarioDefinition> catalog,
    List<TestFixtureCode> fixtureCatalog,
    List<TestScenarioActivation> activeScenarios,
    List<EphemeralModelProfile> ephemeralProviders,
    boolean controlledClock
  ) {
  }

}
