package com.intavern.auth;

import com.intavern.auth.dto.LoginRequest;
import com.intavern.auth.dto.RegisterRequest;
import com.intavern.auth.model.AuthPayloads.AuthResponse;
import com.intavern.auth.model.AuthPayloads.LogoutResponse;
import com.intavern.auth.model.AuthPayloads.MeResponse;
import com.intavern.common.api.ApiResponse;
import com.intavern.common.web.TraceIdFilter;
import com.intavern.config.AppProperties;
import com.intavern.security.BearerTokens;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

  private final AuthService authService;
  private final boolean secureCookie;

  @Autowired
  public AuthController(AuthService authService, AppProperties appProperties) {
    this(authService, appProperties.cookie().secure());
  }

  AuthController(AuthService authService, boolean secureCookie) {
    this.authService = authService;
    this.secureCookie = secureCookie;
  }

  @PostMapping("/register")
  public ApiResponse<AuthResponse> register(
    @Valid @RequestBody RegisterRequest request,
    HttpServletRequest servletRequest,
    HttpServletResponse servletResponse
  ) {
    AuthResponse response = authService.register(request.email(), request.password(), request.nickname(), requestMeta(servletRequest));
    setRefreshCookie(servletResponse, response.refreshToken());
    return ApiResponse.ok(response, traceId(servletRequest));
  }

  @PostMapping("/login")
  public ApiResponse<AuthResponse> login(
    @Valid @RequestBody LoginRequest request,
    HttpServletRequest servletRequest,
    HttpServletResponse servletResponse
  ) {
    AuthResponse response = authService.login(request.email(), request.password(), requestMeta(servletRequest));
    setRefreshCookie(servletResponse, response.refreshToken());
    return ApiResponse.ok(response, traceId(servletRequest));
  }

  @PostMapping("/refresh")
  public ApiResponse<AuthResponse> refresh(HttpServletRequest request, HttpServletResponse response) {
    String refreshToken = refreshToken(request);
    AuthResponse authResponse = authService.refresh(refreshToken, requestMeta(request));
    setRefreshCookie(response, authResponse.refreshToken());
    return ApiResponse.ok(authResponse, traceId(request));
  }

  @PostMapping("/logout")
  public ApiResponse<LogoutResponse> logout(
    @RequestHeader(name = "Authorization", required = false) String authorization,
    HttpServletRequest request,
    HttpServletResponse response
  ) {
    LogoutResponse logoutResponse = authService.logout(BearerTokens.require(authorization));
    clearRefreshCookie(response);
    return ApiResponse.ok(logoutResponse, traceId(request));
  }

  @GetMapping("/me")
  public ApiResponse<MeResponse> me(
    @RequestHeader(name = "Authorization", required = false) String authorization,
    HttpServletRequest request
  ) {
    return ApiResponse.ok(authService.me(BearerTokens.require(authorization)), traceId(request));
  }

  private void setRefreshCookie(HttpServletResponse response, String refreshToken) {
    Cookie cookie = new Cookie("refresh_token", refreshToken);
    cookie.setHttpOnly(true);
    cookie.setSecure(secureCookie);
    cookie.setPath("/api/auth");
    cookie.setMaxAge((int) authService.refreshTokenTtlSeconds());
    response.addCookie(cookie);
  }

  private void clearRefreshCookie(HttpServletResponse response) {
    Cookie cookie = new Cookie("refresh_token", "");
    cookie.setHttpOnly(true);
    cookie.setSecure(secureCookie);
    cookie.setPath("/api/auth");
    cookie.setMaxAge(0);
    response.addCookie(cookie);
  }

  private String refreshToken(HttpServletRequest request) {
    if (request.getCookies() == null) {
      throw new com.intavern.common.error.BusinessException(com.intavern.common.error.ErrorCode.UNAUTHORIZED);
    }
    for (Cookie cookie : request.getCookies()) {
      if ("refresh_token".equals(cookie.getName())) {
        return cookie.getValue();
      }
    }
    throw new com.intavern.common.error.BusinessException(com.intavern.common.error.ErrorCode.UNAUTHORIZED);
  }

  private AuthService.RequestMeta requestMeta(HttpServletRequest request) {
    return new AuthService.RequestMeta(
      request.getRemoteAddr(),
      request.getHeader("User-Agent"),
      Map.of(
        "host", request.getServerName() == null ? "" : request.getServerName(),
        "origin", request.getHeader("Origin") == null ? "" : request.getHeader("Origin")
      )
    );
  }

  private String traceId(HttpServletRequest request) {
    Object traceId = request.getAttribute(TraceIdFilter.MDC_KEY);
    return traceId instanceof String value ? value : "unknown";
  }
}
