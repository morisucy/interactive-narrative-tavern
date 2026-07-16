package com.intavern.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "intavern.email-verification")
public record EmailVerificationProperties(
  boolean bypassEnabled,
  long tokenTtlSeconds
) {
}
