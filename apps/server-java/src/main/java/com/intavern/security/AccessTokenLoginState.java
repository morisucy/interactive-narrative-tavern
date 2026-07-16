package com.intavern.security;

import java.time.Instant;

public interface AccessTokenLoginState {

  void bind(String accessToken, String accountId, Instant expiresAt);

  String accountId(String accessToken);

  void revoke(String accessToken);
}
