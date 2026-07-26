package com.intavern.auth.persistence;

import com.intavern.auth.MailDeliveryPurpose;
import java.time.Instant;

public record AccountMailDeliveryWorkRow(
  String jobId,
  String deliveryId,
  String accountId,
  String deliveryStatus,
  int attemptCount,
  MailDeliveryPurpose purpose,
  String tokenReferenceId,
  String tokenHash,
  Instant tokenExpiresAt,
  Instant tokenUsedAt,
  Instant tokenInvalidatedAt,
  Instant expiresAt,
  Integer formatVersion,
  String keyId,
  byte[] nonce,
  byte[] ciphertext,
  Instant recoverableUntil,
  Instant payloadCreatedAt
) {
}
