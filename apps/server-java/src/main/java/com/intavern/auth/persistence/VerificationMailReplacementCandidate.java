package com.intavern.auth.persistence;

/** Minimal Account data required to replace an unrecoverable verification Delivery. */
public record VerificationMailReplacementCandidate(
  String deliveryId,
  String accountId,
  String email
) {
}
