package com.intavern.auth;

public interface AccountMailDelivery {

  void deliver(AccountMailDeliveryCommand command);
}
