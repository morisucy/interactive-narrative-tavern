package com.intavern.testconsole;

import com.intavern.config.TestConsoleProperties;
import java.net.URI;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class EphemeralProviderRegistry {

  private static final Pattern SCOPE = Pattern.compile("[A-Za-z0-9:_-]{1,128}");

  private final SystemTimeSource systemTime;
  private final ModelEndpointPolicy endpointPolicy;
  private final long maxTtlSeconds;
  private final Map<String, ProviderEntry> entries = new HashMap<>();
  private final Map<String, Long> configurationEpochs = new HashMap<>();

  @Autowired
  public EphemeralProviderRegistry(TestConsoleProperties properties) {
    this(Instant::now, new ModelEndpointPolicy(), properties.maxScenarioTtlSeconds());
  }

  EphemeralProviderRegistry(SystemTimeSource systemTime, ModelEndpointPolicy endpointPolicy) {
    this(systemTime, endpointPolicy, 3600);
  }

  private EphemeralProviderRegistry(
    SystemTimeSource systemTime,
    ModelEndpointPolicy endpointPolicy,
    long maxTtlSeconds
  ) {
    this.systemTime = systemTime;
    this.endpointPolicy = endpointPolicy;
    this.maxTtlSeconds = maxTtlSeconds;
  }

  public EphemeralModelProfile configure(
    String scope,
    String baseUrl,
    String model,
    char[] apiKey,
    long ttlSeconds
  ) {
    requireScope(scope);
    if (model == null || model.isBlank() || model.length() > 160) {
      throw new IllegalArgumentException("Temporary provider model is invalid");
    }
    if (apiKey == null || apiKey.length < 1 || apiKey.length > 4096) {
      throw new IllegalArgumentException("Temporary provider credential is invalid");
    }
    if (ttlSeconds <= 0 || ttlSeconds > maxTtlSeconds) {
      throw new IllegalArgumentException("Temporary provider TTL is outside the configured bound");
    }

    long configurationEpoch;
    synchronized (this) {
      configurationEpoch = configurationEpochs.merge(scope, 1L, Long::sum);
    }

    URI endpoint = endpointPolicy.requirePublicHttps(baseUrl);
    Instant activatedAt = systemTime.instant();
    char[] credential = Arrays.copyOf(apiKey, apiKey.length);
    EphemeralModelProfile profile = new EphemeralModelProfile(
      "test-ephemeral-" + UUID.randomUUID(),
      "TEST_EPHEMERAL",
      scope,
      endpoint,
      model.trim(),
      activatedAt,
      activatedAt.plusSeconds(ttlSeconds)
    );

    synchronized (this) {
      if (configurationEpochs.getOrDefault(scope, 0L) != configurationEpoch) {
        Arrays.fill(credential, '\0');
        throw new IllegalArgumentException("Temporary provider configuration was superseded");
      }
      remove(scope);
      entries.put(scope, new ProviderEntry(profile, credential));
      return profile;
    }
  }

  public synchronized List<EphemeralModelProfile> snapshots() {
    purgeExpired();
    return entries.values().stream()
      .map(ProviderEntry::profile)
      .sorted(Comparator.comparing(EphemeralModelProfile::scope))
      .toList();
  }

  public synchronized Optional<EphemeralModelProfile> snapshot(String scope) {
    purgeExpired();
    ProviderEntry entry = entries.get(scope);
    return entry == null ? Optional.empty() : Optional.of(entry.profile());
  }

  public <T> Optional<T> withCredential(String scope, Function<char[], T> operation) {
    char[] copy;
    synchronized (this) {
      purgeExpired();
      ProviderEntry entry = entries.get(scope);
      if (entry == null) {
        return Optional.empty();
      }
      copy = Arrays.copyOf(entry.credential(), entry.credential().length);
    }
    try {
      return Optional.ofNullable(operation.apply(copy));
    } finally {
      Arrays.fill(copy, '\0');
    }
  }

  public <T> Optional<T> withConfigured(String scope, ProviderOperation<T> operation) {
    EphemeralModelProfile currentProfile;
    char[] copy;
    synchronized (this) {
      purgeExpired();
      ProviderEntry entry = entries.get(scope);
      if (entry == null) {
        return Optional.empty();
      }
      currentProfile = entry.profile();
      copy = Arrays.copyOf(entry.credential(), entry.credential().length);
    }
    try {
      return Optional.ofNullable(operation.apply(currentProfile, copy));
    } finally {
      Arrays.fill(copy, '\0');
    }
  }

  public synchronized void disable(String scope) {
    requireScope(scope);
    configurationEpochs.merge(scope, 1L, Long::sum);
    remove(scope);
  }

  public synchronized void disableAll() {
    entries.keySet().forEach(scope -> configurationEpochs.merge(scope, 1L, Long::sum));
    List.copyOf(entries.keySet()).forEach(this::remove);
  }

  private void purgeExpired() {
    Instant now = systemTime.instant();
    entries.entrySet().stream()
      .filter(entry -> !entry.getValue().profile().expiresAt().isAfter(now))
      .map(Map.Entry::getKey)
      .toList()
      .forEach(this::remove);
  }

  private void remove(String scope) {
    ProviderEntry removed = entries.remove(scope);
    if (removed != null) {
      Arrays.fill(removed.credential(), '\0');
    }
  }

  private void requireScope(String scope) {
    if (scope == null || !SCOPE.matcher(scope).matches()) {
      throw new IllegalArgumentException("Temporary provider scope is invalid");
    }
  }

  private record ProviderEntry(EphemeralModelProfile profile, char[] credential) {
  }

  @FunctionalInterface
  public interface ProviderOperation<T> {
    T apply(EphemeralModelProfile profile, char[] credential);
  }
}
