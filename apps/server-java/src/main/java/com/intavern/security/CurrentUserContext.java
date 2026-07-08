package com.intavern.security;

import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;

public final class CurrentUserContext {

  private static final ThreadLocal<AuthenticatedPrincipal> CURRENT = new ThreadLocal<>();

  private CurrentUserContext() {
  }

  public static void set(AuthenticatedPrincipal principal) {
    CURRENT.set(principal);
  }

  public static AuthenticatedPrincipal get() {
    return CURRENT.get();
  }

  public static AuthenticatedPrincipal require() {
    AuthenticatedPrincipal principal = CURRENT.get();
    if (principal == null) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED);
    }
    return principal;
  }

  public static void clear() {
    CURRENT.remove();
  }
}
