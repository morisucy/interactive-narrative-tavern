package com.intavern.auth.persistence;

import java.time.Instant;

public record AccountMailDeliveryPayloadInsert(
  String deliveryId,
  int formatVersion,
  String keyId,
  byte[] nonce,
  byte[] ciphertext,
  Instant recoverableUntil,
  Instant createdAt
) {
}
