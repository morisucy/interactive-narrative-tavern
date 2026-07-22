package com.intavern.auth;

import com.intavern.auth.PasswordResetService.PasswordResetConfirmationResponse;
import com.intavern.auth.PasswordResetService.PasswordResetRequestResponse;
import com.intavern.auth.dto.PasswordResetConfirmationRequest;
import com.intavern.auth.dto.PasswordResetRequest;
import com.intavern.common.api.ApiResponse;
import com.intavern.common.api.ApiResponseFactory;
import com.intavern.common.web.TraceIdFilter;
import com.intavern.config.AppProperties;
import com.intavern.security.PublicEndpoint;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.time.Duration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class PasswordResetController {

  private final PasswordResetService passwordResetService;
  private final ApiResponseFactory responses;
  private final boolean secureCookie;

  public PasswordResetController(
    PasswordResetService passwordResetService,
    ApiResponseFactory responses,
    AppProperties appProperties
  ) {
    this.passwordResetService = passwordResetService;
    this.responses = responses;
    this.secureCookie = appProperties.cookie().secure();
  }

  @PostMapping("/password-reset-requests")
  @PublicEndpoint
  public ApiResponse<PasswordResetRequestResponse> request(
    @Valid @RequestBody PasswordResetRequest body,
    HttpServletRequest request
  ) {
    String traceId = traceId(request);
    return responses.ok(
      passwordResetService.request(body.email(), request.getRemoteAddr(), traceId),
      traceId
    );
  }

  @PostMapping("/password-reset-confirmations")
  @PublicEndpoint
  public ApiResponse<PasswordResetConfirmationResponse> confirm(
    @Valid @RequestBody PasswordResetConfirmationRequest body,
    HttpServletRequest request,
    HttpServletResponse response
  ) {
    String traceId = traceId(request);
    PasswordResetConfirmationResponse result = passwordResetService.confirm(
      body.token(), body.newPassword(), traceId
    );
    clearRefreshCookie(response);
    return responses.ok(result, traceId);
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

  private String traceId(HttpServletRequest request) {
    Object traceId = request.getAttribute(TraceIdFilter.MDC_KEY);
    return traceId instanceof String value ? value : "unknown";
  }
}
