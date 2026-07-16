package com.intavern.auth;

import java.time.Instant;

public interface VerificationDelivery {

  void deliver(String email, String verificationToken, Instant expiresAt);
}
