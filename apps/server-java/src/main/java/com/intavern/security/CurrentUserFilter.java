package com.intavern.security;

import com.intavern.auth.AuthService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class CurrentUserFilter extends OncePerRequestFilter {

  private final AuthService authService;

  public CurrentUserFilter(AuthService authService) {
    this.authService = authService;
  }

  @Override
  protected void doFilterInternal(
    HttpServletRequest request,
    HttpServletResponse response,
    FilterChain filterChain
  ) throws ServletException, IOException {
    try {
      String token = BearerTokens.optional(request.getHeader("Authorization"));
      if (token != null) {
        CurrentUserContext.set(authService.authenticateAccessToken(token));
      }
      filterChain.doFilter(request, response);
    } finally {
      CurrentUserContext.clear();
    }
  }
}
