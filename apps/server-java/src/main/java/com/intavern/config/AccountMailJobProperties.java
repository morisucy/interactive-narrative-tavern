package com.intavern.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Deployment-managed encryption configuration for recoverable Account mail jobs. */
@ConfigurationProperties(prefix = "intavern.account-mail-job")
public record AccountMailJobProperties(
  String activePayloadKeyId,
  String payloadEncryptionKeys
) {

  @Override
  public String toString() {
    return "AccountMailJobProperties[redacted]";
  }
}
