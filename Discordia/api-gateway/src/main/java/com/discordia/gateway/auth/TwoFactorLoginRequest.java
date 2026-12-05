package com.discordia.gateway.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** {@code code} es el TOTP de la app autenticadora o un código de recuperación. */
public record TwoFactorLoginRequest(
    @NotBlank @Size(max = 128) String challengeToken, @NotBlank @Size(max = 32) String code) {
  @Override
  public String toString() {
    return "TwoFactorLoginRequest[]";
  }
}
