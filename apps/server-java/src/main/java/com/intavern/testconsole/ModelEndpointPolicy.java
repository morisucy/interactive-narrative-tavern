package com.intavern.testconsole;

import com.intavern.config.TestConsoleProperties;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class ModelEndpointPolicy {

  @FunctionalInterface
  public interface HostResolver {
    InetAddress[] resolve(String host) throws UnknownHostException;
  }

  private final HostResolver resolver;
  private final Set<String> trustedFakeIpHosts;

  @Autowired
  public ModelEndpointPolicy(TestConsoleProperties properties) {
    this(InetAddress::getAllByName, properties.trustedFakeIpHosts() == null
      ? Set.of()
      : Set.copyOf(properties.trustedFakeIpHosts()));
  }

  ModelEndpointPolicy(HostResolver resolver) {
    this(resolver, Set.of());
  }

  ModelEndpointPolicy(HostResolver resolver, Set<String> trustedFakeIpHosts) {
    this.resolver = resolver;
    this.trustedFakeIpHosts = trustedFakeIpHosts == null
      ? Set.of()
      : trustedFakeIpHosts.stream()
        .map(value -> value.trim().toLowerCase(Locale.ROOT))
        .filter(value -> !value.isEmpty())
        .collect(Collectors.toUnmodifiableSet());
  }

  public URI requireBrowserLoopback(String value, BrowserModelProvider provider) {
    URI uri = parse(value);
    String host = normalizedHost(uri);
    if (!"http".equalsIgnoreCase(uri.getScheme())
      || uri.getPort() != provider.port()
      || !isLiteralLoopbackHost(host)
      || uri.getUserInfo() != null
      || uri.getQuery() != null
      || uri.getFragment() != null) {
      throw new IllegalArgumentException("Browser-direct model endpoint is not an allowlisted loopback route");
    }
    return uri;
  }

  public URI requirePublicHttps(String value) {
    return resolvePublicHttps(value).uri();
  }

  public ResolvedPublicEndpoint resolvePublicHttps(String value) {
    URI uri = parse(value);
    String host = normalizedHost(uri);
    if (!"https".equalsIgnoreCase(uri.getScheme())
      || (uri.getPort() != -1 && uri.getPort() != 443)
      || uri.getUserInfo() != null
      || uri.getQuery() != null
      || uri.getFragment() != null) {
      throw new IllegalArgumentException("Temporary provider endpoint must be public HTTPS");
    }
    InetAddress[] addresses;
    try {
      addresses = resolver.resolve(host);
    } catch (UnknownHostException exception) {
      throw new IllegalArgumentException("Temporary provider hostname cannot be resolved", exception);
    }
    if (addresses.length == 0) {
      throw new IllegalArgumentException("Temporary provider hostname has no addresses");
    }
    for (InetAddress address : addresses) {
      if (!isPublic(address) && !(trustedFakeIpHosts.contains(host) && isFakeIpAddress(address))) {
        throw new IllegalArgumentException("Temporary provider endpoint resolves to a non-public address");
      }
    }
    return new ResolvedPublicEndpoint(uri, host, addresses);
  }

  private URI parse(String value) {
    try {
      URI uri = new URI(value);
      if (!uri.isAbsolute() || uri.getHost() == null) {
        throw new IllegalArgumentException("Model endpoint must be an absolute URI");
      }
      return uri;
    } catch (URISyntaxException | NullPointerException exception) {
      throw new IllegalArgumentException("Model endpoint is invalid", exception);
    }
  }

  private String normalizedHost(URI uri) {
    String host = uri.getHost().toLowerCase(Locale.ROOT);
    return host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
  }

  private boolean isLiteralLoopbackHost(String host) {
    return "localhost".equals(host) || "127.0.0.1".equals(host) || "::1".equals(host);
  }

  private boolean isPublic(InetAddress address) {
    if (address.isAnyLocalAddress()
      || address.isLoopbackAddress()
      || address.isLinkLocalAddress()
      || address.isSiteLocalAddress()
      || address.isMulticastAddress()) {
      return false;
    }
    byte[] bytes = address.getAddress();
    if (bytes.length == 4) {
      int first = Byte.toUnsignedInt(bytes[0]);
      int second = Byte.toUnsignedInt(bytes[1]);
      return first != 0
        && first != 10
        && first != 127
        && first < 224
        && !(first == 100 && second >= 64 && second <= 127)
        && !(first == 169 && second == 254)
        && !(first == 172 && second >= 16 && second <= 31)
        && !(first == 192 && second == 168)
        && !(first == 198 && (second == 18 || second == 19));
    }
    int first = Byte.toUnsignedInt(bytes[0]);
    return (first & 0xfe) != 0xfc;
  }

  private boolean isFakeIpAddress(InetAddress address) {
    byte[] bytes = address.getAddress();
    if (bytes.length != 4) {
      return false;
    }
    int first = Byte.toUnsignedInt(bytes[0]);
    int second = Byte.toUnsignedInt(bytes[1]);
    return first == 198 && (second == 18 || second == 19);
  }
}
