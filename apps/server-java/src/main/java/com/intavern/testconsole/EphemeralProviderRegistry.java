package com.intavern.testconsole;

import com.intavern.config.TestConsoleProperties;
import java.net.URI;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class EphemeralProviderRegistry {

  private static final Pattern SCOPE = Pattern.compile("[A-Za-z0-9:_-]{1,128}");
  private static final Pattern REVISION_ID = Pattern.compile("[A-Za-z0-9_-]{1,160}");
  private static final Pattern NEW_REVISION_ID = Pattern.compile("test-ephemeral-[A-Za-z0-9_-]{1,145}");
  private static final String CUSTOM_WORLD_SCOPE_PREFIX = "custom-world:";

  private final SystemTimeSource systemTime;
  private final ModelEndpointPolicy endpointPolicy;
  private final long maxTtlSeconds;
  private final Map<String, ProviderEntry> entries = new HashMap<>();
  private final Map<String, Long> configurationEpochs = new HashMap<>();
  private final Map<String, PendingConfiguration> pendingConfigurations = new HashMap<>();
  private final Map<String, RevisionRegistration> revisionRegistrations = new HashMap<>();
  private final Set<String> usedRevisionIds = new HashSet<>();

  @Autowired
  public EphemeralProviderRegistry(TestConsoleProperties properties, ModelEndpointPolicy endpointPolicy) {
    this(Instant::now, endpointPolicy, properties.maxScenarioTtlSeconds());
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
    return configure(scope, baseUrl, model, apiKey, ttlSeconds, null, null);
  }

  public EphemeralModelProfile configure(
    String scope,
    String baseUrl,
    String model,
    char[] apiKey,
    long ttlSeconds,
    String expectedRevisionId
  ) {
    return configure(scope, baseUrl, model, apiKey, ttlSeconds, expectedRevisionId, null);
  }

  public EphemeralModelProfile configure(
    String scope,
    String baseUrl,
    String model,
    char[] apiKey,
    long ttlSeconds,
    String expectedRevisionId,
    String revisionId
  ) {
    requireScope(scope);
    requireOptionalRevision(expectedRevisionId);
    requireOptionalNewRevision(revisionId);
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
    String reservedRevisionId;
    synchronized (this) {
      purgeExpired();
      requireExpectedRevision(scope, expectedRevisionId);
      reservedRevisionId = reserveRevision(revisionId, expectedRevisionId);
      configurationEpoch = configurationEpochs.merge(scope, 1L, Long::sum);
      supersedePendingConfigurations(scope);
      pendingConfigurations.put(
        reservedRevisionId,
        new PendingConfiguration(scope, configurationEpoch)
      );
      revisionRegistrations.put(
        reservedRevisionId,
        new RevisionRegistration(scope, RevisionState.PENDING)
      );
    }

    char[] credential = Arrays.copyOf(apiKey, apiKey.length);
    boolean activated = false;
    try {
      URI endpoint = endpointPolicy.requirePublicHttps(baseUrl);
      Instant activatedAt = systemTime.instant();
      EphemeralModelProfile profile = new EphemeralModelProfile(
        reservedRevisionId,
        "TEST_EPHEMERAL",
        scope,
        endpoint,
        model.trim(),
        activatedAt,
        activatedAt.plusSeconds(ttlSeconds)
      );

      synchronized (this) {
        PendingConfiguration pending = pendingConfigurations.get(reservedRevisionId);
        if (
          configurationEpochs.getOrDefault(scope, 0L) != configurationEpoch
            || pending == null
            || !pending.matches(scope, configurationEpoch)
        ) {
          throw new RevisionConflictException();
        }
        purgeExpired();
        requireExpectedRevision(scope, expectedRevisionId);
        remove(scope, RevisionState.SUPERSEDED);
        entries.put(scope, new ProviderEntry(profile, credential));
        pendingConfigurations.remove(reservedRevisionId);
        transitionRevision(reservedRevisionId, RevisionState.ACTIVE);
        activated = true;
        return profile;
      }
    } finally {
      if (!activated) {
        Arrays.fill(credential, '\0');
        synchronized (this) {
          PendingConfiguration pending = pendingConfigurations.get(reservedRevisionId);
          if (pending != null && pending.matches(scope, configurationEpoch)) {
            pendingConfigurations.remove(reservedRevisionId);
            transitionRevision(reservedRevisionId, RevisionState.DISABLED);
          }
        }
      }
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

  /** Resolves exact scope, its custom-World account scope, then the explicit global fallback. */
  public synchronized Optional<EphemeralModelProfile> resolvedSnapshot(String scope) {
    requireScope(scope);
    purgeExpired();
    ProviderEntry entry = resolvedEntry(scope);
    return entry == null ? Optional.empty() : Optional.of(entry.profile());
  }

  /** Reads the exact revision pinned when the provider request was planned, without allowing drift. */
  public <T> Optional<T> withResolved(
    String scope,
    String expectedRevisionId,
    ProviderOperation<T> operation
  ) {
    requireScope(scope);
    if (expectedRevisionId == null || expectedRevisionId.isBlank()) {
      throw new IllegalArgumentException("Temporary provider revision is invalid");
    }
    Objects.requireNonNull(operation, "operation");

    EphemeralModelProfile profile;
    char[] copy;
    synchronized (this) {
      purgeExpired();
      ProviderEntry entry = entryForRevision(scope, expectedRevisionId);
      if (entry == null) {
        return Optional.empty();
      }
      profile = entry.profile();
      copy = Arrays.copyOf(entry.credential(), entry.credential().length);
    }
    try {
      return Optional.ofNullable(operation.apply(profile, copy));
    } finally {
      Arrays.fill(copy, '\0');
    }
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

  public synchronized boolean disable(String scope, String expectedRevisionId) {
    requireScope(scope);
    requireRevision(expectedRevisionId);
    purgeExpired();
    RevisionRegistration registration = revisionRegistrations.get(expectedRevisionId);
    if (registration != null && !registration.scope().equals(scope)) {
      throw new RevisionConflictException();
    }
    PendingConfiguration pending = pendingConfigurations.get(expectedRevisionId);
    if (pending != null && pending.scope().equals(scope)) {
      pendingConfigurations.remove(expectedRevisionId);
      if (configurationEpochs.getOrDefault(scope, 0L) == pending.configurationEpoch()) {
        configurationEpochs.merge(scope, 1L, Long::sum);
      }
      transitionRevision(expectedRevisionId, RevisionState.DISABLED);
      return true;
    }
    ProviderEntry current = entries.get(scope);
    if (current != null && !current.profile().revisionId().equals(expectedRevisionId)) {
      tombstoneUnknownRevision(scope, expectedRevisionId);
      throw new RevisionConflictException();
    }
    if (current != null) {
      configurationEpochs.merge(scope, 1L, Long::sum);
      supersedePendingConfigurations(scope);
      remove(scope, RevisionState.DISABLED);
      return true;
    }
    if (hasPendingConfigurationForScope(scope)) {
      tombstoneUnknownRevision(scope, expectedRevisionId);
      throw new RevisionConflictException();
    }
    if (registration != null) {
      if (registration.state() == RevisionState.SUPERSEDED) {
        throw new RevisionConflictException();
      }
      transitionRevision(expectedRevisionId, RevisionState.DISABLED);
      return true;
    }
    return tombstoneUnknownRevision(scope, expectedRevisionId);
  }

  public synchronized void disableAll() {
    // Include scopes whose DNS validation is still in flight, otherwise a late
    // configuration could become active after the disable-all operation.
    List.copyOf(configurationEpochs.keySet())
      .forEach(scope -> configurationEpochs.merge(scope, 1L, Long::sum));
    List.copyOf(pendingConfigurations.keySet()).forEach(revisionId -> {
      pendingConfigurations.remove(revisionId);
      transitionRevision(revisionId, RevisionState.DISABLED);
    });
    List.copyOf(entries.keySet()).forEach(scope -> remove(scope, RevisionState.DISABLED));
  }

  private ProviderEntry resolvedEntry(String scope) {
    ProviderEntry exact = entries.get(scope);
    if (exact != null) {
      return exact;
    }
    String accountScope = customWorldAccountScope(scope);
    ProviderEntry account = accountScope == null ? null : entries.get(accountScope);
    return account != null ? account : entries.get("global");
  }

  private ProviderEntry entryForRevision(String scope, String expectedRevisionId) {
    ProviderEntry exact = entries.get(scope);
    if (hasRevision(exact, expectedRevisionId)) {
      return exact;
    }
    String accountScope = customWorldAccountScope(scope);
    ProviderEntry account = accountScope == null ? null : entries.get(accountScope);
    if (hasRevision(account, expectedRevisionId)) {
      return account;
    }
    ProviderEntry global = entries.get("global");
    return hasRevision(global, expectedRevisionId) ? global : null;
  }

  private String customWorldAccountScope(String scope) {
    if (!scope.startsWith(CUSTOM_WORLD_SCOPE_PREFIX)) {
      return null;
    }
    String accountScope = scope.substring(CUSTOM_WORLD_SCOPE_PREFIX.length());
    return accountScope.isEmpty() ? null : accountScope;
  }

  private boolean hasRevision(ProviderEntry entry, String expectedRevisionId) {
    return entry != null && entry.profile().revisionId().equals(expectedRevisionId);
  }

  private void requireExpectedRevision(String scope, String expectedRevisionId) {
    ProviderEntry current = entries.get(scope);
    boolean matches = current == null
      ? expectedRevisionId == null
      : current.profile().revisionId().equals(expectedRevisionId);
    if (!matches) {
      throw new RevisionConflictException();
    }
  }

  private String reserveRevision(String requestedRevisionId, String expectedRevisionId) {
    if (requestedRevisionId != null) {
      if (requestedRevisionId.equals(expectedRevisionId) || !usedRevisionIds.add(requestedRevisionId)) {
        throw new RevisionConflictException();
      }
      return requestedRevisionId;
    }

    String generatedRevisionId;
    do {
      generatedRevisionId = "test-ephemeral-" + UUID.randomUUID();
    } while (!usedRevisionIds.add(generatedRevisionId));
    return generatedRevisionId;
  }

  private void supersedePendingConfigurations(String scope) {
    pendingConfigurations.entrySet().stream()
      .filter(entry -> entry.getValue().scope().equals(scope))
      .map(Map.Entry::getKey)
      .toList()
      .forEach(revisionId -> {
        pendingConfigurations.remove(revisionId);
        transitionRevision(revisionId, RevisionState.SUPERSEDED);
      });
  }

  private boolean hasPendingConfigurationForScope(String scope) {
    return pendingConfigurations.values().stream()
      .anyMatch(pending -> pending.scope().equals(scope));
  }

  private boolean tombstoneUnknownRevision(String scope, String revisionId) {
    if (!NEW_REVISION_ID.matcher(revisionId).matches()) {
      return false;
    }
    if (usedRevisionIds.add(revisionId)) {
      revisionRegistrations.put(
        revisionId,
        new RevisionRegistration(scope, RevisionState.DISABLED)
      );
    }
    return true;
  }

  private void transitionRevision(String revisionId, RevisionState state) {
    RevisionRegistration registration = revisionRegistrations.get(revisionId);
    if (registration != null) {
      revisionRegistrations.put(revisionId, new RevisionRegistration(registration.scope(), state));
    }
  }

  private void purgeExpired() {
    Instant now = systemTime.instant();
    entries.entrySet().stream()
      .filter(entry -> !entry.getValue().profile().expiresAt().isAfter(now))
      .map(Map.Entry::getKey)
      .toList()
      .forEach(scope -> remove(scope, RevisionState.DISABLED));
  }

  private void remove(String scope, RevisionState state) {
    ProviderEntry removed = entries.remove(scope);
    if (removed != null) {
      Arrays.fill(removed.credential(), '\0');
      transitionRevision(removed.profile().revisionId(), state);
    }
  }

  private void requireScope(String scope) {
    if (scope == null || !SCOPE.matcher(scope).matches()) {
      throw new IllegalArgumentException("Temporary provider scope is invalid");
    }
  }

  private void requireOptionalRevision(String revisionId) {
    if (revisionId != null && !REVISION_ID.matcher(revisionId).matches()) {
      throw new IllegalArgumentException("Temporary provider revision is invalid");
    }
  }

  private void requireOptionalNewRevision(String revisionId) {
    if (revisionId != null && !NEW_REVISION_ID.matcher(revisionId).matches()) {
      throw new IllegalArgumentException("Temporary provider revision is invalid");
    }
  }

  private void requireRevision(String revisionId) {
    if (revisionId == null || !REVISION_ID.matcher(revisionId).matches()) {
      throw new IllegalArgumentException("Temporary provider revision is invalid");
    }
  }

  static final class RevisionConflictException extends IllegalArgumentException {

    private RevisionConflictException() {
      super("Temporary provider revision does not match the current configuration");
    }
  }

  private record ProviderEntry(EphemeralModelProfile profile, char[] credential) {
  }

  private record PendingConfiguration(String scope, long configurationEpoch) {

    private boolean matches(String expectedScope, long expectedConfigurationEpoch) {
      return scope.equals(expectedScope) && configurationEpoch == expectedConfigurationEpoch;
    }
  }

  private record RevisionRegistration(String scope, RevisionState state) {
  }

  private enum RevisionState {
    PENDING,
    ACTIVE,
    DISABLED,
    SUPERSEDED
  }

  @FunctionalInterface
  public interface ProviderOperation<T> {
    T apply(EphemeralModelProfile profile, char[] credential);
  }
}
