package com.intavern.security;

import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;

public final class BearerTokens {

  private static final String PREFIX = "Bearer ";

  private BearerTokens() {
  }

  public static String require(String authorization) {
    if (authorization == null || !authorization.startsWith(PREFIX) || authorization.length() <= PREFIX.length()) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED);
    }
    return authorization.substring(PREFIX.length()).trim();
  }

  public static String optional(String authorization) {
    if (authorization == null || !authorization.startsWith(PREFIX) || authorization.length() <= PREFIX.length()) {
      return null;
    }
    return authorization.substring(PREFIX.length()).trim();
  }
}
