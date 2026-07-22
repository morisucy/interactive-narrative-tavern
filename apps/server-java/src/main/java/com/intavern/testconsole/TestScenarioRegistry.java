package com.intavern.testconsole;

import com.intavern.config.ControllableClock;
import com.intavern.config.TestConsoleProperties;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class TestScenarioRegistry {

  private static final Pattern SCOPE = Pattern.compile("[A-Za-z0-9:_-]{1,128}");
  private static final Pattern ACCOUNT_SCOPE = Pattern.compile("account:[A-Za-z0-9_-]{1,120}");

  private final long maxTtlSeconds;
  private final SystemTimeSource systemTime;
  private final ControllableClock applicationClock;
  private final ModelEndpointPolicy endpointPolicy;
  private final Map<ScenarioKey, TestScenarioActivation> activations = new HashMap<>();

  @Autowired
  public TestScenarioRegistry(
    TestConsoleProperties properties,
    ControllableClock applicationClock,
    ModelEndpointPolicy endpointPolicy
  ) {
    this(properties.maxScenarioTtlSeconds(), Instant::now, applicationClock, endpointPolicy);
  }

  TestScenarioRegistry(
    long maxTtlSeconds,
    SystemTimeSource systemTime,
    ControllableClock applicationClock
  ) {
    this(maxTtlSeconds, systemTime, applicationClock, new ModelEndpointPolicy(host -> new java.net.InetAddress[] { }));
  }

  TestScenarioRegistry(
    long maxTtlSeconds,
    SystemTimeSource systemTime,
    ControllableClock applicationClock,
    ModelEndpointPolicy endpointPolicy
  ) {
    this.maxTtlSeconds = maxTtlSeconds;
    this.systemTime = systemTime;
    this.applicationClock = applicationClock;
    this.endpointPolicy = endpointPolicy;
  }

  public synchronized TestScenarioActivation activate(
    TestScenarioCode code,
    String scope,
    long ttlSeconds,
    Map<String, String> requestedParameters
  ) {
    validateActivation(code, scope, ttlSeconds, requestedParameters);
    Map<String, String> parameters = Map.copyOf(requestedParameters == null ? Map.of() : requestedParameters);
    purgeExpired();
    if (code.isFakeModelScenario()) {
      EnumSet.allOf(TestScenarioCode.class).stream()
        .filter(TestScenarioCode::isFakeModelScenario)
        .forEach(other -> activations.remove(new ScenarioKey(other, scope)));
    }
    if (code.isMailFailureScenario()) {
      EnumSet.allOf(TestScenarioCode.class).stream()
        .filter(TestScenarioCode::isMailFailureScenario)
        .forEach(other -> activations.remove(new ScenarioKey(other, scope)));
    }
    if (code.isBrowserModelScenario()) {
      activations.remove(new ScenarioKey(TestScenarioCode.BROWSER_OLLAMA, scope));
      activations.remove(new ScenarioKey(TestScenarioCode.BROWSER_LM_STUDIO, scope));
    }
    Instant activatedAt = systemTime.instant();
    TestScenarioActivation activation = new TestScenarioActivation(
      code,
      code.category(),
      scope,
      activatedAt,
      activatedAt.plusSeconds(ttlSeconds),
      parameters
    );
    activations.put(new ScenarioKey(code, scope), activation);
    if (code == TestScenarioCode.CLOCK_FIXED) {
      applicationClock.freeze(Instant.parse(parameters.get("instant")));
    }
    return activation;
  }

  public synchronized void validateActivation(
    TestScenarioCode code,
    String scope,
    long ttlSeconds,
    Map<String, String> requestedParameters
  ) {
    Objects.requireNonNull(code, "code");
    if (scope == null || !SCOPE.matcher(scope).matches()) {
      throw new IllegalArgumentException("Test Scenario scope is invalid");
    }
    if (ttlSeconds <= 0 || ttlSeconds > maxTtlSeconds) {
      throw new IllegalArgumentException("Test Scenario TTL is outside the configured bound");
    }
    Map<String, String> parameters = Map.copyOf(requestedParameters == null ? Map.of() : requestedParameters);
    if (!code.allowedParameters().containsAll(parameters.keySet())) {
      throw new IllegalArgumentException("Test Scenario contains unsupported parameters");
    }
    validateParameters(code, scope, parameters);
  }

  public synchronized boolean deactivate(TestScenarioCode code, String scope) {
    TestScenarioActivation removed = activations.remove(new ScenarioKey(code, scope));
    if (removed != null && code == TestScenarioCode.CLOCK_FIXED) {
      applicationClock.reset();
    }
    return removed != null;
  }

  public synchronized boolean isActive(TestScenarioCode code, String scope) {
    purgeExpired();
    return activations.containsKey(new ScenarioKey(code, scope))
      || activations.containsKey(new ScenarioKey(code, "global"));
  }

  public synchronized boolean consume(TestScenarioCode code, String scope) {
    return consumeActivation(code, scope) != null;
  }

  public synchronized TestScenarioActivation consumeActivation(TestScenarioCode code, String scope) {
    purgeExpired();
    ScenarioKey exact = new ScenarioKey(code, scope);
    TestScenarioActivation activation = activations.remove(exact);
    if (activation != null) {
      return activation;
    }
    return activations.remove(new ScenarioKey(code, "global"));
  }

  public synchronized TestScenarioActivation consumeMailFailureActivation(String accountScope) {
    purgeExpired();
    TestScenarioActivation exact = removeMailFailureActivation(accountScope);
    return exact != null ? exact : removeMailFailureActivation("global");
  }

  public synchronized List<TestScenarioActivation> active() {
    purgeExpired();
    return activations.values().stream()
      .sorted(Comparator.comparing((TestScenarioActivation value) -> value.code().name())
        .thenComparing(TestScenarioActivation::scope))
      .toList();
  }

  public List<TestScenarioDefinition> catalog() {
    return EnumSet.allOf(TestScenarioCode.class).stream()
      .map(code -> new TestScenarioDefinition(code, code.category(), code.allowedParameters()))
      .toList();
  }

  public synchronized TestScenarioActivation activeFakeModelScenario(String scope) {
    purgeExpired();
    TestScenarioActivation exact = activations.values().stream()
      .filter(value -> value.code().isFakeModelScenario())
      .filter(value -> value.scope().equals(scope))
      .findFirst()
      .orElse(null);
    if (exact != null) {
      return exact;
    }
    return activations.values().stream()
      .filter(value -> value.code().isFakeModelScenario())
      .filter(value -> value.scope().equals("global"))
      .findFirst()
      .orElse(null);
  }

  private void validateParameters(TestScenarioCode code, String scope, Map<String, String> parameters) {
    if (code == TestScenarioCode.EMAIL_VERIFICATION_BYPASS) {
      if (!"global".equals(scope) || !parameters.isEmpty()) {
        throw new IllegalArgumentException("Email verification bypass is global only");
      }
    } else if (code == TestScenarioCode.CLOCK_FIXED) {
      if (!"global".equals(scope) || parameters.size() != 1 || !parameters.containsKey("instant")) {
        throw new IllegalArgumentException("Controlled Clock requires one global instant");
      }
      try {
        Instant.parse(parameters.get("instant"));
      } catch (DateTimeParseException exception) {
        throw new IllegalArgumentException("Controlled Clock instant is invalid", exception);
      }
    } else if (code == TestScenarioCode.FAKE_LLM_SLOW
      || code == TestScenarioCode.GENERATION_DISCONNECT
      || code == TestScenarioCode.GENERATION_CANCEL_COMMIT_RACE) {
      long delay = parseLong(parameters.getOrDefault("delayMs", "1000"), "delayMs");
      if (delay < 1 || delay > 120_000) {
        throw new IllegalArgumentException("Fake LLM delay is outside the supported range");
      }
    } else if (code == TestScenarioCode.BROWSER_OLLAMA) {
      requireBrowserModelParameters(parameters);
      endpointPolicy.requireBrowserLoopback(parameters.get("baseUrl"), BrowserModelProvider.OLLAMA);
    } else if (code == TestScenarioCode.BROWSER_LM_STUDIO) {
      requireBrowserModelParameters(parameters);
      endpointPolicy.requireBrowserLoopback(parameters.get("baseUrl"), BrowserModelProvider.LM_STUDIO);
    } else if (code.isMailFailureScenario()) {
      if (!("global".equals(scope) || ACCOUNT_SCOPE.matcher(scope).matches())) {
        throw new IllegalArgumentException("Mail failure scenario scope must be global or one Account");
      }
      if (!parameters.isEmpty()) {
        throw new IllegalArgumentException("Mail failure scenarios do not accept parameters");
      }
    } else if (!parameters.isEmpty()) {
      throw new IllegalArgumentException("This Test Scenario does not accept parameters");
    }
  }

  private TestScenarioActivation removeMailFailureActivation(String scope) {
    return EnumSet.allOf(TestScenarioCode.class).stream()
      .filter(TestScenarioCode::isMailFailureScenario)
      .map(code -> activations.remove(new ScenarioKey(code, scope)))
      .filter(Objects::nonNull)
      .findFirst()
      .orElse(null);
  }

  private void requireBrowserModelParameters(Map<String, String> parameters) {
    String model = parameters.get("model");
    if (parameters.size() != 2
      || !parameters.containsKey("baseUrl")
      || model == null
      || model.isBlank()
      || model.length() > 160) {
      throw new IllegalArgumentException("Browser-direct model scenario requires baseUrl and model");
    }
  }

  private long parseLong(String value, String name) {
    try {
      return Long.parseLong(value);
    } catch (NumberFormatException exception) {
      throw new IllegalArgumentException(name + " must be a number", exception);
    }
  }

  private void purgeExpired() {
    Instant now = systemTime.instant();
    List<TestScenarioActivation> expired = new ArrayList<>();
    activations.values().stream()
      .filter(value -> !value.expiresAt().isAfter(now))
      .forEach(expired::add);
    expired.forEach(value -> {
      activations.remove(new ScenarioKey(value.code(), value.scope()));
      if (value.code() == TestScenarioCode.CLOCK_FIXED) {
        applicationClock.reset();
      }
    });
  }

  private record ScenarioKey(TestScenarioCode code, String scope) {
  }
}
