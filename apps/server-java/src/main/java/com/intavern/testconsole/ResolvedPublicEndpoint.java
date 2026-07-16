package com.intavern.testconsole;

import java.net.InetAddress;
import java.net.URI;
import java.util.Arrays;

public record ResolvedPublicEndpoint(
  URI uri,
  String host,
  InetAddress[] addresses
) {
  public ResolvedPublicEndpoint {
    addresses = Arrays.copyOf(addresses, addresses.length);
  }

  @Override
  public InetAddress[] addresses() {
    return Arrays.copyOf(addresses, addresses.length);
  }
}
