package com.intavern.testconsole;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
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
    registry.configure("global", "https://provider.example/v1", "model", "key".toCharArray(), 60);

    registry.disable("global");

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
    registry.configure("global", "https://provider.example/v1", "model", "key".toCharArray(), 60);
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

      registry.disable("global");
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
    registry.configure("global", "https://provider.example/v1", "model", "old-key".toCharArray(), 60);

    try (var executor = Executors.newFixedThreadPool(2)) {
      var reconfigure = executor.submit(() -> registry.configure(
        "global",
        "https://provider.example/v1",
        "model",
        "new-key".toCharArray(),
        60
      ));
      assertThat(resolutionStarted.await(1, TimeUnit.SECONDS)).isTrue();

      var disable = executor.submit(() -> registry.disable("global"));
      disable.get(250, TimeUnit.MILLISECONDS);

      releaseResolution.countDown();
      assertThatThrownBy(() -> reconfigure.get(1, TimeUnit.SECONDS))
        .hasCauseInstanceOf(IllegalArgumentException.class);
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
