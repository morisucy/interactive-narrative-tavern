package com.intavern.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class VerificationDeliveryConfig {

  private static final Logger LOGGER = LoggerFactory.getLogger(VerificationDeliveryConfig.class);

  @Bean
  @ConditionalOnMissingBean(VerificationDelivery.class)
  VerificationDelivery deferredVerificationDelivery() {
    return (email, verificationToken, expiresAt) -> {
      LOGGER.warn("Email verification delivery is unavailable expiresAt={}", expiresAt);
      throw new IllegalStateException("Email verification delivery is unavailable");
    };
  }
}
