package com.intavern.auth;

/** Exclusive, fenced ownership of one persisted Account Mail Delivery Job. */
public record AccountMailDeliveryJobClaim(
  String deliveryId,
  String leaseOwner,
  long fenceToken,
  int claimCount
) {
}
