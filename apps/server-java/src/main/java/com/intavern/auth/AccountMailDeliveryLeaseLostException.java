package com.intavern.auth;

public final class AccountMailDeliveryLeaseLostException extends RuntimeException {

  public AccountMailDeliveryLeaseLostException(String deliveryId) {
    super("Account Mail Delivery Job lease was lost for Delivery " + deliveryId);
  }
}
