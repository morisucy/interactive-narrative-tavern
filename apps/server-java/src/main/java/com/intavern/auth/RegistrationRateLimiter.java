package com.intavern.auth;

@FunctionalInterface
public interface RegistrationRateLimiter {

  void check(String email, String sourceIp);

  static RegistrationRateLimiter permitAll() {
    return (email, sourceIp) -> { };
  }
}
