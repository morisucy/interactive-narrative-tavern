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
    UserPayload user,
    CapabilitiesPayload capabilities
  ) {
  }

  public record MeResponse(
    boolean authenticated,
    SessionPayload session,
    UserPayload user,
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

  public record UserPayload(
    String userId,
    String email,
    String nickname,
    String role,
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
    String planCode,
    String planName,
    int dailyTurnLimit,
    int dailyTokenLimit,
    int maxCharacterCount,
    int maxActiveSessionCount,
    boolean canUploadCustomWorld,
    boolean canUsePremiumModels,
    Instant effectiveFrom,
    Instant effectiveTo
  ) {
  }

  public record MenuPayload(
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
