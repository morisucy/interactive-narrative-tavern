package com.intavern.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "intavern")
public record AppProperties(
  @NotBlank String frontendUrl,
  @NotBlank String adminUrl,
  @Valid MinioProperties minio,
  @Valid AuthProperties auth,
  @Valid CookieProperties cookie,
  @Valid DevUserProperties devUser,
  @Valid LlmProperties llm
) {
  public record MinioProperties(
    @NotBlank String endpoint,
    @NotBlank String accessKey,
    @NotBlank String secretKey,
    @NotBlank String bucket
  ) {
  }

  public record AuthProperties(
    long accessTokenTtlSeconds,
    long refreshTokenTtlSeconds,
    int failedLoginLimit,
    long failedLoginWindowSeconds,
    long failedLoginLockSeconds,
    int registrationEmailLimit,
    int registrationIpLimit,
    long registrationWindowSeconds
  ) {
  }

  public record CookieProperties(
    boolean secure
  ) {
  }

  public record DevUserProperties(
    @NotBlank String email,
    @NotBlank String displayName
  ) {
  }

  public record LlmProperties(
    @NotBlank String baseUrl,
    @NotBlank String apiKey,
    @NotBlank String model,
    int maxConcurrency,
    long requestTimeoutMs,
    @NotBlank String ollamaBaseUrl
  ) {
  }
}
