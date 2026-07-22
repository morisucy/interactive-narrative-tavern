package com.intavern.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PasswordResetConfirmationRequest(
  @NotBlank @Size(max = 256) String token,
  @NotBlank @Size(min = 8, max = 120) String newPassword
) {
}
