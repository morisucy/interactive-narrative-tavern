package com.intavern.auth;

public interface PasswordResetRateLimiter {

  void check(String email, String sourceIp);
}
