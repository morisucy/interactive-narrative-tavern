package com.intavern.testconsole;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Locale;
import org.apache.hc.client5.http.DnsResolver;

public class PinnedDnsResolver implements DnsResolver {

  private final String host;
  private final InetAddress[] addresses;

  public PinnedDnsResolver(ResolvedPublicEndpoint endpoint) {
    this.host = endpoint.host().toLowerCase(Locale.ROOT);
    this.addresses = endpoint.addresses();
  }

  @Override
  public InetAddress[] resolve(String requestedHost) throws UnknownHostException {
    if (!host.equals(requestedHost.toLowerCase(Locale.ROOT))) {
      throw new UnknownHostException("Host is outside the pinned temporary Provider endpoint");
    }
    return addresses.clone();
  }

  @Override
  public String resolveCanonicalHostname(String requestedHost) throws UnknownHostException {
    if (!host.equals(requestedHost.toLowerCase(Locale.ROOT))) {
      throw new UnknownHostException("Host is outside the pinned temporary Provider endpoint");
    }
    return host;
  }
}
