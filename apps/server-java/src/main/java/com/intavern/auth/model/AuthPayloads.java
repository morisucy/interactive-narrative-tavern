package com.intavern.auth.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class AuthPayloads {

  private AuthPayloads() {
  }

  public record AuthResponse(
    String accessToken,
    @JsonIgnore String refreshToken,
    SessionPayload session,
    AccountPayload account,
    CapabilitiesPayload capabilities
  ) {
  }

  public record RegistrationResponse(
    AccountPayload account,
    boolean verificationRequired,
    AuthResponse authentication
  ) {
  }

  public record MeResponse(
    boolean authenticated,
    SessionPayload session,
    AccountPayload account,
    CapabilitiesPayload capabilities
  ) {
  }

  public record LogoutResponse(boolean ok) {
  }

  public record SessionPayload(
    String sessionId,
    Instant expiresAt,
    Instant lastActiveAt
  ) {
  }

  public record AccountPayload(
    String accountId,
    String email,
    String nickname,
    String status,
    ProfilePayload profile
  ) {
  }

  public record ProfilePayload(
    String displayName,
    String locale,
    String timezone
  ) {
  }

  public record CapabilitiesPayload(
    List<String> roles,
    List<String> permissionCodes,
    Map<String, Boolean> featureFlags,
    List<String> enabledFeatures,
    QuotaPayload currentQuota,
    List<MenuPayload> menus
  ) {
  }

  public record QuotaPayload(
    String quotaPlanRevisionId,
    String planCode,
    String planName,
    int dailyTurnLimit,
    int dailyTokenLimit,
    int maxCharacterCount,
    int maxActiveSessionCount,
    boolean canUploadCustomWorld,
    boolean canUsePremiumModels,
    Instant effectiveFrom,
    Instant effectiveTo,
    List<QuotaMeterPayload> meters
  ) {
  }

  public record QuotaMeterPayload(
    String metric,
    String windowUnit,
    int windowSize,
    long limit,
    long consumed,
    long reserved,
    long adjustment,
    long remaining,
    Instant windowStart,
    Instant resetAt
  ) {
  }

  public record MenuPayload(
    String clientApplicationCode,
    String code,
    String name,
    String path,
    String icon,
    String parentId,
    String menuType,
    int sortNo
  ) {
  }
}
