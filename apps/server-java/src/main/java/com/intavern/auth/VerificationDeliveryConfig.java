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
  @ConditionalOnMissingBean(AccountMailDelivery.class)
  AccountMailDelivery deferredAccountMailDelivery() {
    return command -> {
      LOGGER.warn(
        "Account mail delivery is unavailable deliveryId={} purpose={} expiresAt={}",
        command.deliveryId(), command.purpose(), command.expiresAt()
      );
      throw new IllegalStateException("Account mail delivery is unavailable");
    };
  }
}
