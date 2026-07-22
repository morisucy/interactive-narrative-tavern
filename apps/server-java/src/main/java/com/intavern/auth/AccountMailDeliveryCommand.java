package com.intavern.auth;

import java.time.Instant;

public record AccountMailDeliveryCommand(
  String deliveryId,
  MailDeliveryPurpose purpose,
  String recipient,
  String rawToken,
  Instant expiresAt
) {
}
