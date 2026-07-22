package com.intavern.auth;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.intavern.auth.dto.LoginRequest;
import com.intavern.auth.dto.RegisterRequest;
import com.intavern.auth.dto.VerifyEmailRequest;
import com.intavern.auth.model.AuthPayloads.AuthResponse;
import com.intavern.auth.AuthService.EmailVerificationResendResponse;
import com.intavern.auth.model.AuthPayloads.LogoutResponse;
import com.intavern.auth.model.AuthPayloads.MeResponse;
import com.intavern.auth.model.AuthPayloads.RegistrationResponse;
import com.intavern.common.api.ApiResponse;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.web.TraceIdFilter;
import com.intavern.config.AppProperties;
import com.intavern.security.BearerTokens;
import com.intavern.security.PublicEndpoint;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

  private final AuthService authService;
  private final RegistrationRateLimiter registrationRateLimiter;
  private final ApiResponseFactory responses;
  private final boolean secureCookie;
  private final Set<String> trustedOrigins;

  @Autowired
  public AuthController(
    AuthService authService,
    AppProperties appProperties,
    ApiResponseFactory responses,
    RegistrationRateLimiter registrationRateLimiter
  ) {
    this(
      authService,
      appProperties.cookie().secure(),
      trustedOrigins(appProperties),
      responses,
      registrationRateLimiter
    );
  }

  AuthController(AuthService authService, boolean secureCookie, ApiResponseFactory responses) {
    this(authService, secureCookie, Set.of(), responses, RegistrationRateLimiter.permitAll());
  }

  AuthController(
    AuthService authService,
    boolean secureCookie,
    Set<String> trustedOrigins,
    ApiResponseFactory responses,
    RegistrationRateLimiter registrationRateLimiter
  ) {
    this.authService = authService;
    this.registrationRateLimiter = registrationRateLimiter;
    this.secureCookie = secureCookie;
    this.trustedOrigins = trustedOrigins;
    this.responses = responses;
  }

  @PostMapping("/register")
  @PublicEndpoint
  public ApiResponse<RegistrationResponse> register(
    @Valid @RequestBody RegisterRequest request,
    HttpServletRequest servletRequest,
    HttpServletResponse servletResponse
  ) {
    registrationRateLimiter.check(request.email(), servletRequest.getRemoteAddr());
    RegistrationResponse response = authService.register(
      request.email(),
      request.password(),
      request.nickname(),
      requestMeta(servletRequest)
    );
    if (response.authentication() != null) {
      setRefreshCookie(servletResponse, response.authentication().refreshToken());
    }
    return responses.ok(response, traceId(servletRequest));
  }

  @PostMapping("/login")
  @PublicEndpoint
  public ApiResponse<AuthResponse> login(
    @Valid @RequestBody LoginRequest request,
    HttpServletRequest servletRequest,
    HttpServletResponse servletResponse
  ) {
    AuthResponse response = authService.login(request.email(), request.password(), requestMeta(servletRequest));
    setRefreshCookie(servletResponse, response.refreshToken());
    return responses.ok(response, traceId(servletRequest));
  }

  @PostMapping("/verify-email")
  @PublicEndpoint
  public ApiResponse<AuthResponse> verifyEmail(
    @Valid @RequestBody VerifyEmailRequest request,
    HttpServletRequest servletRequest,
    HttpServletResponse servletResponse
  ) {
    AuthResponse response = authService.verifyEmail(request.token(), requestMeta(servletRequest));
    setRefreshCookie(servletResponse, response.refreshToken());
    return responses.ok(response, traceId(servletRequest));
  }

  @PostMapping("/email-verification-resends")
  @SaCheckLogin
  public ApiResponse<EmailVerificationResendResponse> resendOwnVerification(
    @RequestHeader(name = "Authorization", required = false) String authorization,
    HttpServletRequest request
  ) {
    return responses.ok(
      authService.resendOwnVerification(BearerTokens.require(authorization), traceId(request)),
      traceId(request)
    );
  }

  @PostMapping("/refresh")
  @PublicEndpoint
  public ApiResponse<AuthResponse> refresh(HttpServletRequest request, HttpServletResponse response) {
    assertTrustedBrowserRequest(request);
    String refreshToken = refreshToken(request);
    AuthResponse authResponse = authService.refresh(refreshToken, requestMeta(request));
    setRefreshCookie(response, authResponse.refreshToken());
    return responses.ok(authResponse, traceId(request));
  }

  @PostMapping("/logout")
  @PublicEndpoint
  public ApiResponse<LogoutResponse> logout(
    @RequestHeader(name = "Authorization", required = false) String authorization,
    HttpServletRequest request,
    HttpServletResponse response
  ) {
    assertTrustedBrowserRequest(request);
    LogoutResponse logoutResponse = authService.logout(
      BearerTokens.optional(authorization),
      optionalRefreshToken(request)
    );
    clearRefreshCookie(response);
    return responses.ok(logoutResponse, traceId(request));
  }

  @GetMapping("/me")
  @SaCheckLogin
  public ApiResponse<MeResponse> me(
    @RequestHeader(name = "Authorization", required = false) String authorization,
    HttpServletRequest request
  ) {
    return responses.ok(authService.me(BearerTokens.require(authorization)), traceId(request));
  }

  private void setRefreshCookie(HttpServletResponse response, String refreshToken) {
    ResponseCookie cookie = ResponseCookie.from("refresh_token", refreshToken)
      .httpOnly(true)
      .secure(secureCookie)
      .sameSite("Lax")
      .path("/api/v1/auth")
      .maxAge(Duration.ofSeconds(authService.refreshTokenTtlSeconds()))
      .build();
    response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
  }

  private void clearRefreshCookie(HttpServletResponse response) {
    ResponseCookie cookie = ResponseCookie.from("refresh_token", "")
      .httpOnly(true)
      .secure(secureCookie)
      .sameSite("Lax")
      .path("/api/v1/auth")
      .maxAge(Duration.ZERO)
      .build();
    response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
  }

  private String refreshToken(HttpServletRequest request) {
    String refreshToken = optionalRefreshToken(request);
    if (refreshToken != null) {
      return refreshToken;
    }
    throw new com.intavern.common.error.BusinessException(com.intavern.common.error.ErrorCode.UNAUTHORIZED);
  }

  private String optionalRefreshToken(HttpServletRequest request) {
    if (request.getCookies() == null) {
      return null;
    }
    for (jakarta.servlet.http.Cookie cookie : request.getCookies()) {
      if ("refresh_token".equals(cookie.getName())) {
        return cookie.getValue();
      }
    }
    return null;
  }

  private void assertTrustedBrowserRequest(HttpServletRequest request) {
    String fetchSite = request.getHeader("Sec-Fetch-Site");
    if ("cross-site".equalsIgnoreCase(fetchSite)) {
      throw new com.intavern.common.error.BusinessException(com.intavern.common.error.ErrorCode.FORBIDDEN);
    }
    String origin = request.getHeader("Origin");
    if (origin == null) {
      return;
    }
    String normalizedOrigin;
    try {
      normalizedOrigin = normalizeOrigin(origin);
    } catch (IllegalArgumentException exception) {
      throw new com.intavern.common.error.BusinessException(com.intavern.common.error.ErrorCode.FORBIDDEN);
    }
    if (!trustedOrigins.contains(normalizedOrigin) && !requestOrigin(request).equals(normalizedOrigin)) {
      throw new com.intavern.common.error.BusinessException(com.intavern.common.error.ErrorCode.FORBIDDEN);
    }
  }

  private static String requestOrigin(HttpServletRequest request) {
    String scheme = request.getScheme().toLowerCase(Locale.ROOT);
    String host = request.getServerName().toLowerCase(Locale.ROOT);
    int port = request.getServerPort();
    boolean defaultPort = ("http".equals(scheme) && port == 80) || ("https".equals(scheme) && port == 443);
    return scheme + "://" + host + (defaultPort ? "" : ":" + port);
  }

  private static String normalizeOrigin(String value) {
    URI uri = URI.create(value);
    String scheme = uri.getScheme();
    String host = uri.getHost();
    if (scheme == null || host == null || uri.getUserInfo() != null) {
      throw new IllegalArgumentException("Invalid browser origin");
    }
    int port = uri.getPort();
    String normalizedScheme = scheme.toLowerCase(Locale.ROOT);
    if (!"http".equals(normalizedScheme) && !"https".equals(normalizedScheme)) {
      throw new IllegalArgumentException("Browser origin must use HTTP or HTTPS");
    }
    boolean defaultPort = ("http".equals(normalizedScheme) && port == 80)
      || ("https".equals(normalizedScheme) && port == 443);
    return normalizedScheme + "://" + host.toLowerCase(Locale.ROOT) + (port < 0 || defaultPort ? "" : ":" + port);
  }

  private static Set<String> trustedOrigins(AppProperties properties) {
    return Set.copyOf(new HashSet<>(List.of(
      normalizeOrigin(properties.frontendUrl()),
      normalizeOrigin(properties.adminUrl())
    )));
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
