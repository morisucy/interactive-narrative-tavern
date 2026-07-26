package com.intavern.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "intavern.runtime")
public record RuntimeRoleProperties(RuntimeRole role) {

  public RuntimeRoleProperties {
    role = role == null ? RuntimeRole.COMBINED : role;
  }

  public enum RuntimeRole {
    COMBINED,
    API,
    WORKER
  }
}
