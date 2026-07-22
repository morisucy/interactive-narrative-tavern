package com.intavern.testconsole;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class EphemeralProviderRegistryTest {

  @Test
  void keepsTheKeyOutOfSnapshotsAndClearsItAtExpiry() {
    MutableTime time = new MutableTime(Instant.parse("2026-07-16T00:00:00Z"));
    ModelEndpointPolicy policy = new ModelEndpointPolicy(host -> new java.net.InetAddress[] {
      java.net.InetAddress.getByAddress(new byte[] { 8, 8, 8, 8 })
    });
    EphemeralProviderRegistry registry = new EphemeralProviderRegistry(time, policy);

    EphemeralModelProfile profile = registry.configure(
      "attempt:opening",
      "https://provider.example/v1",
      "test-model",
      "memory-secret".toCharArray(),
      60
    );

    assertThat(profile.profileKind()).isEqualTo("TEST_EPHEMERAL");
    assertThat(profile.toString()).doesNotContain("memory-secret");
    assertThat(registry.withCredential("attempt:opening", key -> new String(key))).contains("memory-secret");

    time.advance(Duration.ofSeconds(61));
    assertThat(registry.snapshot("attempt:opening")).isEmpty();
    assertThat(registry.withCredential("attempt:opening", key -> new String(key))).isEmpty();
  }

  @Test
  void disableRemovesTheProfileAndCredential() {
    MutableTime time = new MutableTime(Instant.parse("2026-07-16T00:00:00Z"));
    ModelEndpointPolicy policy = new ModelEndpointPolicy(host -> new java.net.InetAddress[] {
      java.net.InetAddress.getByAddress(new byte[] { 8, 8, 4, 4 })
    });
    EphemeralProviderRegistry registry = new EphemeralProviderRegistry(time, policy);
    EphemeralModelProfile profile = registry.configure(
      "global", "https://provider.example/v1", "model", "key".toCharArray(), 60
    );

    assertThat(registry.disable("global", profile.revisionId())).isTrue();

    assertThat(registry.snapshot("global")).isEmpty();
    assertThat(registry.withCredential("global", key -> new String(key))).isEmpty();
  }

  @Test
  void disableDoesNotWaitForAnInFlightProviderCall() throws Exception {
    MutableTime time = new MutableTime(Instant.parse("2026-07-16T00:00:00Z"));
    ModelEndpointPolicy policy = new ModelEndpointPolicy(host -> new java.net.InetAddress[] {
      java.net.InetAddress.getByAddress(new byte[] { 8, 8, 4, 4 })
    });
    EphemeralProviderRegistry registry = new EphemeralProviderRegistry(time, policy);
    EphemeralModelProfile configured = registry.configure(
      "global", "https://provider.example/v1", "model", "key".toCharArray(), 60
    );
    CountDownLatch entered = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);

    try (var executor = Executors.newSingleThreadExecutor()) {
      var call = executor.submit(() -> registry.withConfigured("global", (profile, credential) -> {
        entered.countDown();
        try {
          release.await();
        } catch (InterruptedException exception) {
          Thread.currentThread().interrupt();
        }
        return profile.revisionId();
      }));
      assertThat(entered.await(1, TimeUnit.SECONDS)).isTrue();

      assertThat(registry.disable("global", configured.revisionId())).isTrue();
      assertThat(registry.snapshot("global")).isEmpty();

      release.countDown();
      assertThat(call.get(1, TimeUnit.SECONDS)).isPresent();
    }
  }

  @Test
  void isolatesProfilesAndCredentialsByScope() throws Exception {
    ModelEndpointPolicy policy = new ModelEndpointPolicy(host -> new java.net.InetAddress[] {
      java.net.InetAddress.getByAddress(new byte[] { 8, 8, 8, 8 })
    });
    EphemeralProviderRegistry registry = new EphemeralProviderRegistry(Instant::now, policy);

    registry.configure("attempt:one", "https://one.example/v1", "model-one", "key-one".toCharArray(), 60);
    registry.configure("attempt:two", "https://two.example/v1", "model-two", "key-two".toCharArray(), 60);

    assertThat(registry.withConfigured("attempt:one", (profile, key) -> profile.model() + ":" + new String(key)))
      .contains("model-one:key-one");
    assertThat(registry.withConfigured("attempt:two", (profile, key) -> profile.model() + ":" + new String(key)))
      .contains("model-two:key-two");
    assertThat(registry.withConfigured("attempt:missing", (profile, key) -> profile.model())).isEmpty();
  }

  @Test
  void createOnlyConfigurationDoesNotOverwriteAnExistingRevision() throws Exception {
    ModelEndpointPolicy policy = new ModelEndpointPolicy(host -> new java.net.InetAddress[] {
      java.net.InetAddress.getByAddress(new byte[] { 8, 8, 8, 8 })
    });
    EphemeralProviderRegistry registry = new EphemeralProviderRegistry(Instant::now, policy);
    EphemeralModelProfile existing = registry.configure(
      "owned-scope", "https://provider.example/v1", "existing-model", "existing-key".toCharArray(), 60
    );

    assertThatThrownBy(() -> registry.configure(
      "owned-scope", "https://provider.example/v1", "unknown-model", "unknown-key".toCharArray(), 60
    )).isInstanceOf(IllegalArgumentException.class);
    assertThat(registry.snapshot("owned-scope")).contains(existing);
    assertThat(registry.withCredential("owned-scope", String::new)).contains("existing-key");
  }

  @Test
  void honorsUniqueRequestedRevisionsForInitialAndReplacementConfigurations() throws Exception {
    ModelEndpointPolicy policy = new ModelEndpointPolicy(host -> new java.net.InetAddress[] {
      java.net.InetAddress.getByAddress(new byte[] { 8, 8, 8, 8 })
    });
    EphemeralProviderRegistry registry = new EphemeralProviderRegistry(Instant::now, policy);

    EphemeralModelProfile initial = registry.configure(
      "owned-scope",
      "https://provider.example/v1",
      "initial-model",
      "initial-key".toCharArray(),
      60,
      null,
      "test-ephemeral-requested-initial"
    );
    EphemeralModelProfile replacement = registry.configure(
      "owned-scope",
      "https://provider.example/v1",
      "replacement-model",
      "replacement-key".toCharArray(),
      60,
      initial.revisionId(),
      "test-ephemeral-requested-replacement"
    );

    assertThat(initial.revisionId()).isEqualTo("test-ephemeral-requested-initial");
    assertThat(replacement.revisionId()).isEqualTo("test-ephemeral-requested-replacement");
    assertThat(registry.withResolved(
      "owned-scope",
      initial.revisionId(),
      (profile, key) -> profile.model()
    )).isEmpty();
  }

  @Test
  void rejectsARequestedRevisionThatWasAlreadyUsed() throws Exception {
    ModelEndpointPolicy policy = new ModelEndpointPolicy(host -> new java.net.InetAddress[] {
      java.net.InetAddress.getByAddress(new byte[] { 8, 8, 8, 8 })
    });
    EphemeralProviderRegistry registry = new EphemeralProviderRegistry(Instant::now, policy);
    String revisionId = "test-ephemeral-no-aba";
    EphemeralModelProfile initial = registry.configure(
      "owned-scope",
      "https://provider.example/v1",
      "initial-model",
      "initial-key".toCharArray(),
      60,
      null,
      revisionId
    );
    registry.disable("owned-scope", initial.revisionId());

    assertThatThrownBy(() -> registry.configure(
      "other-scope",
      "https://provider.example/v1",
      "reused-model",
      "reused-key".toCharArray(),
      60,
      null,
      revisionId
    )).isInstanceOf(EphemeralProviderRegistry.RevisionConflictException.class);
    assertThat(registry.snapshot("other-scope")).isEmpty();
  }

  @Test
  void rejectsUsingTheExpectedRevisionAsItsOwnReplacement() throws Exception {
    ModelEndpointPolicy policy = new ModelEndpointPolicy(host -> new java.net.InetAddress[] {
      java.net.InetAddress.getByAddress(new byte[] { 8, 8, 8, 8 })
    });
    EphemeralProviderRegistry registry = new EphemeralProviderRegistry(Instant::now, policy);
    EphemeralModelProfile initial = registry.configure(
      "owned-scope",
      "https://provider.example/v1",
      "initial-model",
      "initial-key".toCharArray(),
      60,
      null,
      "test-ephemeral-same-revision"
    );

    assertThatThrownBy(() -> registry.configure(
      "owned-scope",
      "https://provider.example/v1",
      "replacement-model",
      "replacement-key".toCharArray(),
      60,
      initial.revisionId(),
      initial.revisionId()
    )).isInstanceOf(EphemeralProviderRegistry.RevisionConflictException.class);
    assertThat(registry.snapshot("owned-scope")).contains(initial);
    assertThat(registry.withCredential("owned-scope", String::new)).contains("initial-key");
  }

  @Test
  void disableBeforeConfigureTombstonesTheRequestedRevision() throws Exception {
    ModelEndpointPolicy policy = new ModelEndpointPolicy(host -> new java.net.InetAddress[] {
      java.net.InetAddress.getByAddress(new byte[] { 8, 8, 8, 8 })
    });
    EphemeralProviderRegistry registry = new EphemeralProviderRegistry(Instant::now, policy);
    String revisionId = "test-ephemeral-delete-before-put";

    assertThat(registry.disable("owned-scope", revisionId)).isTrue();
    assertThat(registry.disable("owned-scope", revisionId)).isTrue();
    assertThatThrownBy(() -> registry.configure(
      "owned-scope",
      "https://provider.example/v1",
      "late-model",
      "late-key".toCharArray(),
      60,
      null,
      revisionId
    )).isInstanceOf(EphemeralProviderRegistry.RevisionConflictException.class);
    assertThat(registry.snapshot("owned-scope")).isEmpty();
  }

  @Test
  void supersededCleanupTombstonesALateRevisionWithoutRemovingTheCurrentOne() throws Exception {
    ModelEndpointPolicy policy = new ModelEndpointPolicy(host -> new java.net.InetAddress[] {
      java.net.InetAddress.getByAddress(new byte[] { 8, 8, 8, 8 })
    });
    EphemeralProviderRegistry registry = new EphemeralProviderRegistry(Instant::now, policy);
    EphemeralModelProfile current = registry.configure(
      "owned-scope", "https://provider.example/v1", "current-model", "current-key".toCharArray(), 60
    );
    String lateRevisionId = "test-ephemeral-late-after-conflict";

    assertThatThrownBy(() -> registry.disable("owned-scope", lateRevisionId))
      .isInstanceOf(EphemeralProviderRegistry.RevisionConflictException.class);
    assertThat(registry.snapshot("owned-scope")).contains(current);
    assertThat(registry.disable("owned-scope", current.revisionId())).isTrue();
    assertThatThrownBy(() -> registry.configure(
      "owned-scope",
      "https://provider.example/v1",
      "late-model",
      "late-key".toCharArray(),
      60,
      null,
      lateRevisionId
    )).isInstanceOf(EphemeralProviderRegistry.RevisionConflictException.class);
  }

  @Test
  void revisionRegisteredToAnotherScopeReturnsConflict() throws Exception {
    ModelEndpointPolicy policy = new ModelEndpointPolicy(host -> new java.net.InetAddress[] {
      java.net.InetAddress.getByAddress(new byte[] { 8, 8, 8, 8 })
    });
    EphemeralProviderRegistry registry = new EphemeralProviderRegistry(Instant::now, policy);
    EphemeralModelProfile configured = registry.configure(
      "scope-one",
      "https://provider.example/v1",
      "model",
      "key".toCharArray(),
      60,
      null,
      "test-ephemeral-cross-scope"
    );

    assertThatThrownBy(() -> registry.disable("scope-two", configured.revisionId()))
      .isInstanceOf(EphemeralProviderRegistry.RevisionConflictException.class);
    assertThat(registry.snapshot("scope-one")).contains(configured);
  }

  @Test
  void resolvesAnAccountProviderBeforeTheGlobalFallbackAndKeepsItsRevisionPinned() throws Exception {
    ModelEndpointPolicy policy = new ModelEndpointPolicy(host -> new java.net.InetAddress[] {
      java.net.InetAddress.getByAddress(new byte[] { 8, 8, 8, 8 })
    });
    EphemeralProviderRegistry registry = new EphemeralProviderRegistry(Instant::now, policy);
    EphemeralModelProfile global = registry.configure(
      "global", "https://global.example/v1", "global-model", "global-key".toCharArray(), 60
    );
    EphemeralModelProfile account = registry.configure(
      "account-1", "https://account.example/v1", "account-model", "account-key".toCharArray(), 60
    );

    assertThat(registry.resolvedSnapshot("account-1")).contains(account);
    assertThat(registry.resolvedSnapshot("account-2")).contains(global);
    assertThat(registry.withResolved(
      "account-1",
      account.revisionId(),
      (profile, key) -> profile.model() + ":" + new String(key)
    )).contains("account-model:account-key");
    assertThat(registry.withResolved(
      "account-1",
      "missing-revision",
      (profile, key) -> profile.model()
    )).isEmpty();
  }

  @Test
  void keepsUsingThePinnedGlobalRevisionWhenAnExactProviderIsConfiguredLater() throws Exception {
    ModelEndpointPolicy policy = new ModelEndpointPolicy(host -> new java.net.InetAddress[] {
      java.net.InetAddress.getByAddress(new byte[] { 8, 8, 8, 8 })
    });
    EphemeralProviderRegistry registry = new EphemeralProviderRegistry(Instant::now, policy);
    EphemeralModelProfile global = registry.configure(
      "global", "https://global.example/v1", "global-model", "global-key".toCharArray(), 60
    );

    registry.configure(
      "account-1", "https://account.example/v1", "account-model", "account-key".toCharArray(), 60
    );

    assertThat(registry.withResolved(
      "account-1",
      global.revisionId(),
      (profile, key) -> profile.model() + ":" + new String(key)
    )).contains("global-model:global-key");
  }

  @Test
  void resolvesCustomWorldScopesThroughTheirAccountBeforeGlobal() throws Exception {
    ModelEndpointPolicy policy = new ModelEndpointPolicy(host -> new java.net.InetAddress[] {
      java.net.InetAddress.getByAddress(new byte[] { 8, 8, 8, 8 })
    });
    EphemeralProviderRegistry registry = new EphemeralProviderRegistry(Instant::now, policy);
    registry.configure(
      "global", "https://global.example/v1", "global-model", "global-key".toCharArray(), 60
    );
    EphemeralModelProfile account = registry.configure(
      "account-1", "https://account.example/v1", "account-model", "account-key".toCharArray(), 60
    );

    assertThat(registry.resolvedSnapshot("custom-world:account-1")).contains(account);
    assertThat(registry.withResolved(
      "custom-world:account-1",
      account.revisionId(),
      (profile, key) -> profile.model() + ":" + new String(key)
    )).contains("account-model:account-key");
  }

  @Test
  void exactCustomWorldScopeOverridesItsAccountProviderDuringInitialResolution() throws Exception {
    ModelEndpointPolicy policy = new ModelEndpointPolicy(host -> new java.net.InetAddress[] {
      java.net.InetAddress.getByAddress(new byte[] { 8, 8, 8, 8 })
    });
    EphemeralProviderRegistry registry = new EphemeralProviderRegistry(Instant::now, policy);
    EphemeralModelProfile account = registry.configure(
      "account-1", "https://account.example/v1", "account-model", "account-key".toCharArray(), 60
    );
    EphemeralModelProfile exact = registry.configure(
      "custom-world:account-1", "https://world.example/v1", "world-model", "world-key".toCharArray(), 60
    );

    assertThat(registry.resolvedSnapshot("custom-world:account-1")).contains(exact);
    assertThat(registry.withResolved(
      "custom-world:account-1",
      account.revisionId(),
      (profile, key) -> profile.model() + ":" + new String(key)
    )).contains("account-model:account-key");
  }

  @Test
  void rejectsAReplacedRevisionInsteadOfUsingTheNewCredential() throws Exception {
    ModelEndpointPolicy policy = new ModelEndpointPolicy(host -> new java.net.InetAddress[] {
      java.net.InetAddress.getByAddress(new byte[] { 8, 8, 8, 8 })
    });
    EphemeralProviderRegistry registry = new EphemeralProviderRegistry(Instant::now, policy);
    EphemeralModelProfile original = registry.configure(
      "account-1", "https://provider.example/v1", "old-model", "old-key".toCharArray(), 60
    );
    registry.configure(
      "account-1", "https://provider.example/v1", "new-model", "new-key".toCharArray(), 60,
      original.revisionId()
    );

    assertThat(registry.withResolved(
      "account-1",
      original.revisionId(),
      (profile, key) -> profile.model() + ":" + new String(key)
    )).isEmpty();
  }

  @Test
  void staleRevisionDoesNotRemoveAReplacementRevision() throws Exception {
    ModelEndpointPolicy policy = new ModelEndpointPolicy(host -> new java.net.InetAddress[] {
      java.net.InetAddress.getByAddress(new byte[] { 8, 8, 8, 8 })
    });
    EphemeralProviderRegistry registry = new EphemeralProviderRegistry(Instant::now, policy);
    EphemeralModelProfile original = registry.configure(
      "owned-scope", "https://provider.example/v1", "original-model", "original-key".toCharArray(), 60
    );
    EphemeralModelProfile replacement = registry.configure(
      "owned-scope", "https://provider.example/v1", "replacement-model", "replacement-key".toCharArray(), 60,
      original.revisionId()
    );

    assertThatThrownBy(() -> registry.disable("owned-scope", original.revisionId()))
      .isInstanceOf(EphemeralProviderRegistry.RevisionConflictException.class);
    assertThat(registry.snapshot("owned-scope")).contains(replacement);
    assertThat(registry.withCredential("owned-scope", String::new)).contains("replacement-key");
  }

  @Test
  void disableDoesNotWaitForSlowDnsResolution() throws Exception {
    CountDownLatch resolutionStarted = new CountDownLatch(1);
    CountDownLatch releaseResolution = new CountDownLatch(1);
    AtomicInteger resolutions = new AtomicInteger();
    ModelEndpointPolicy policy = new ModelEndpointPolicy(host -> {
      if (resolutions.incrementAndGet() > 1) {
        resolutionStarted.countDown();
        try {
          releaseResolution.await();
        } catch (InterruptedException exception) {
          Thread.currentThread().interrupt();
        }
      }
      return new java.net.InetAddress[] {
        java.net.InetAddress.getByAddress(new byte[] { 8, 8, 8, 8 })
      };
    });
    EphemeralProviderRegistry registry = new EphemeralProviderRegistry(Instant::now, policy);
    EphemeralModelProfile existing = registry.configure(
      "global", "https://provider.example/v1", "model", "old-key".toCharArray(), 60
    );

    try (var executor = Executors.newFixedThreadPool(2)) {
      var reconfigure = executor.submit(() -> registry.configure(
        "global",
        "https://provider.example/v1",
        "model",
        "new-key".toCharArray(),
        60,
        existing.revisionId()
      ));
      assertThat(resolutionStarted.await(1, TimeUnit.SECONDS)).isTrue();

      var disable = executor.submit(() -> registry.disable("global", existing.revisionId()));
      disable.get(250, TimeUnit.MILLISECONDS);

      releaseResolution.countDown();
      assertThatThrownBy(() -> reconfigure.get(1, TimeUnit.SECONDS))
        .hasCauseInstanceOf(IllegalArgumentException.class);
    } finally {
      releaseResolution.countDown();
    }
  }

  @Test
  void disableAllPreventsAnInFlightConfigurationFromActivatingLater() throws Exception {
    CountDownLatch resolutionStarted = new CountDownLatch(1);
    CountDownLatch releaseResolution = new CountDownLatch(1);
    ModelEndpointPolicy policy = new ModelEndpointPolicy(host -> {
      resolutionStarted.countDown();
      try {
        releaseResolution.await();
      } catch (InterruptedException exception) {
        Thread.currentThread().interrupt();
      }
      return new java.net.InetAddress[] {
        java.net.InetAddress.getByAddress(new byte[] { 8, 8, 8, 8 })
      };
    });
    EphemeralProviderRegistry registry = new EphemeralProviderRegistry(Instant::now, policy);

    try (var executor = Executors.newSingleThreadExecutor()) {
      var configure = executor.submit(() -> registry.configure(
        "account:new",
        "https://provider.example/v1",
        "model",
        "key".toCharArray(),
        60
      ));
      assertThat(resolutionStarted.await(1, TimeUnit.SECONDS)).isTrue();

      registry.disableAll();
      releaseResolution.countDown();

      assertThatThrownBy(() -> configure.get(1, TimeUnit.SECONDS))
        .hasCauseInstanceOf(IllegalArgumentException.class);
      assertThat(registry.resolvedSnapshot("account:new")).isEmpty();
    } finally {
      releaseResolution.countDown();
    }
  }

  @Test
  void disableCancelsAnInFlightConfigurationByItsRequestedRevision() throws Exception {
    CountDownLatch resolutionStarted = new CountDownLatch(1);
    CountDownLatch releaseResolution = new CountDownLatch(1);
    ModelEndpointPolicy policy = new ModelEndpointPolicy(host -> {
      resolutionStarted.countDown();
      try {
        releaseResolution.await();
      } catch (InterruptedException exception) {
        Thread.currentThread().interrupt();
      }
      return new java.net.InetAddress[] {
        java.net.InetAddress.getByAddress(new byte[] { 8, 8, 8, 8 })
      };
    });
    EphemeralProviderRegistry registry = new EphemeralProviderRegistry(Instant::now, policy);
    String revisionId = "test-ephemeral-pending-delete";

    try (var executor = Executors.newSingleThreadExecutor()) {
      var configure = executor.submit(() -> registry.configure(
        "account:pending",
        "https://provider.example/v1",
        "model",
        "key".toCharArray(),
        60,
        null,
        revisionId
      ));
      assertThat(resolutionStarted.await(1, TimeUnit.SECONDS)).isTrue();

      assertThat(registry.disable("account:pending", revisionId)).isTrue();
      releaseResolution.countDown();

      assertThatThrownBy(() -> configure.get(1, TimeUnit.SECONDS))
        .hasCauseInstanceOf(EphemeralProviderRegistry.RevisionConflictException.class);
      assertThat(registry.snapshot("account:pending")).isEmpty();
    } finally {
      releaseResolution.countDown();
    }
  }

  private static final class MutableTime implements SystemTimeSource {
    private Instant now;

    private MutableTime(Instant now) {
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
