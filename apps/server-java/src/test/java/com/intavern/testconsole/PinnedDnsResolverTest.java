package com.intavern.testconsole;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetAddress;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class PinnedDnsResolverTest {

  @Test
  void connectsOnlyToAddressesThatPassedThePublicEndpointCheck() throws Exception {
    AtomicInteger resolutions = new AtomicInteger();
    InetAddress publicAddress = InetAddress.getByAddress(new byte[] { 8, 8, 8, 8 });
    InetAddress reboundPrivateAddress = InetAddress.getByAddress(new byte[] { 127, 0, 0, 1 });
    ModelEndpointPolicy policy = new ModelEndpointPolicy(host ->
      resolutions.incrementAndGet() == 1
        ? new InetAddress[] { publicAddress }
        : new InetAddress[] { reboundPrivateAddress }
    );

    ResolvedPublicEndpoint endpoint = policy.resolvePublicHttps("https://provider.example/v1");
    PinnedDnsResolver resolver = new PinnedDnsResolver(endpoint);

    assertThat(resolver.resolve("provider.example")).containsExactly(publicAddress);
    assertThat(resolutions).hasValue(1);
  }
}
