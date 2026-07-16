package com.intavern.security;

import com.intavern.auth.AuthService;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class CurrentUserInterceptor implements HandlerInterceptor {

  private final AuthService authService;
  private final AccessTokenLoginState accessTokenLoginState;

  public CurrentUserInterceptor(AuthService authService, AccessTokenLoginState accessTokenLoginState) {
    this.authService = authService;
    this.accessTokenLoginState = accessTokenLoginState;
  }

  @Override
  public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
    String token = BearerTokens.optional(request.getHeader("Authorization"));
    if (token == null) {
      return true;
    }
    try {
      CurrentUserContext.set(authService.authenticateAccessToken(token));
      return true;
    } catch (BusinessException exception) {
      accessTokenLoginState.revoke(token);
      if (exception.errorCode() == ErrorCode.UNAUTHORIZED && isPublic(handler)) {
        return true;
      }
      throw exception;
    }
  }

  @Override
  public void afterCompletion(
    HttpServletRequest request,
    HttpServletResponse response,
    Object handler,
    Exception exception
  ) {
    CurrentUserContext.clear();
  }

  private boolean isPublic(Object handler) {
    return handler instanceof HandlerMethod method && method.hasMethodAnnotation(PublicEndpoint.class);
  }
}
