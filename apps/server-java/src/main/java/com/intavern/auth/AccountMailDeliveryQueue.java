package com.intavern.auth;

/** Persists recoverable provider work for one already-created Mail Delivery. */
public interface AccountMailDeliveryQueue {

  void enqueue(AccountMailDeliveryCommand command);
}
