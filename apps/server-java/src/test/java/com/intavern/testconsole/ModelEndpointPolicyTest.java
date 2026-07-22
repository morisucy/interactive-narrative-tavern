package com.intavern.testconsole;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ModelEndpointPolicyTest {

  private final ModelEndpointPolicy policy = new ModelEndpointPolicy(host -> switch (host) {
    case "provider.example" -> new java.net.InetAddress[] { address(8, 8, 8, 8) };
    case "private.example" -> new java.net.InetAddress[] { address(192, 168, 1, 2) };
    default -> new java.net.InetAddress[] { };
  });

  @Test
  void browserDirectOnlyAllowsLoopbackOllamaAndLmStudio() {
    assertThat(policy.requireBrowserLoopback("http://127.0.0.1:11434", BrowserModelProvider.OLLAMA))
      .isEqualTo(URI.create("http://127.0.0.1:11434"));
    assertThat(policy.requireBrowserLoopback("http://localhost:1234/v1", BrowserModelProvider.LM_STUDIO))
      .isEqualTo(URI.create("http://localhost:1234/v1"));

    assertThatThrownBy(() -> policy.requireBrowserLoopback("http://192.168.1.20:11434", BrowserModelProvider.OLLAMA))
      .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> policy.requireBrowserLoopback("https://provider.example", BrowserModelProvider.OLLAMA))
      .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> policy.requireBrowserLoopback("http://127.0.0.1:8080", BrowserModelProvider.OLLAMA))
      .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void ephemeralProviderRequiresPublicHttpsWithoutEmbeddedCredentials() {
    assertThat(policy.requirePublicHttps("https://provider.example/v1"))
      .isEqualTo(URI.create("https://provider.example/v1"));

    assertThatThrownBy(() -> policy.requirePublicHttps("http://provider.example/v1"))
      .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> policy.requirePublicHttps("https://user:secret@provider.example/v1"))
      .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> policy.requirePublicHttps("https://private.example/v1"))
      .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> policy.requirePublicHttps("https://127.0.0.1/v1"))
      .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void onlyAllowlistedHostsMayUseTheLocalProxyFakeIpRange() {
    ModelEndpointPolicy fakeIpPolicy = new ModelEndpointPolicy(
      host -> new java.net.InetAddress[] { address(198, 18, 0, 8) },
      Set.of(" API.DEEPSEEK.COM ")
    );
    ModelEndpointPolicy privateIpPolicy = new ModelEndpointPolicy(
      host -> new java.net.InetAddress[] { address(192, 168, 1, 2) },
      Set.of("api.deepseek.com")
    );

    assertThat(fakeIpPolicy.requirePublicHttps("https://api.deepseek.com"))
      .isEqualTo(URI.create("https://api.deepseek.com"));
    assertThatThrownBy(() -> fakeIpPolicy.requirePublicHttps("https://provider.example"))
      .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> privateIpPolicy.requirePublicHttps("https://api.deepseek.com"))
      .isInstanceOf(IllegalArgumentException.class);
  }

  private static java.net.InetAddress address(int a, int b, int c, int d) {
    try {
      return java.net.InetAddress.getByAddress(new byte[] { (byte) a, (byte) b, (byte) c, (byte) d });
    } catch (java.net.UnknownHostException exception) {
      throw new AssertionError(exception);
    }
  }
}
