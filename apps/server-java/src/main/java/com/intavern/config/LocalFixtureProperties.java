package com.intavern.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "intavern.fixtures")
public record LocalFixtureProperties(
  boolean enabled,
  String adminPassword,
  String testerPassword,
  String playerPassword
) {
}
