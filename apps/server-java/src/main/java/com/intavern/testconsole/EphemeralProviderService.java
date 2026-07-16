package com.intavern.testconsole;

import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import org.springframework.stereotype.Service;

@Service
public class EphemeralProviderService {

  private final EphemeralProviderRegistry registry;
  private final EphemeralProviderTransport transport;

  public EphemeralProviderService(
    EphemeralProviderRegistry registry,
    EphemeralProviderTransport transport
  ) {
    this.registry = registry;
    this.transport = transport;
  }

  public EphemeralProviderProbe probe(String scope) {
    return registry.withConfigured(scope, transport::probe)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
  }
}
