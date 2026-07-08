package com.intavern.security;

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

  public static void clear() {
    CURRENT.remove();
  }
}
