package com.intavern.config;

import com.intavern.config.RuntimeRoleProperties.RuntimeRole;
import org.springframework.stereotype.Component;

/** Central role decision for scheduled consumers that claim persisted Jobs. */
@Component
public class RuntimeJobGate {

  private final RuntimeRoleProperties properties;

  public RuntimeJobGate(RuntimeRoleProperties properties) {
    this.properties = properties;
  }

  public boolean allowsPersistentJobConsumption() {
    return properties.role() != RuntimeRole.API;
  }
}
