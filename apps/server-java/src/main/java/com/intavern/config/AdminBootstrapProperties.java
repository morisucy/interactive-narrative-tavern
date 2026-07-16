package com.intavern.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "intavern.admin-bootstrap")
public record AdminBootstrapProperties(
  boolean enabled,
  String email,
  String password,
  String nickname
) {
}
