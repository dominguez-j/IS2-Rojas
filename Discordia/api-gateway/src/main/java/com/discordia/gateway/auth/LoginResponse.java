package com.discordia.gateway.auth;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * {@code recoveryCodeUsed} y {@code remainingRecoveryCodes} solo vienen cuando la sesión se obtuvo
 * con el segundo factor, para que el cliente recomiende regenerar los códigos de recuperación.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LoginResponse(
    String accessToken,
    String refreshToken,
    String tokenType,
    long expiresIn,
    long refreshExpiresIn,
    Boolean recoveryCodeUsed,
    Integer remainingRecoveryCodes)
    implements LoginResult {

  public LoginResponse(
      String accessToken,
      String refreshToken,
      String tokenType,
      long expiresIn,
      long refreshExpiresIn) {
    this(accessToken, refreshToken, tokenType, expiresIn, refreshExpiresIn, null, null);
  }

  /** Copia sin el refresh token, para cuando viaja en la cookie HttpOnly. */
  LoginResponse withoutRefreshToken() {
    return new LoginResponse(
        accessToken,
        null,
        tokenType,
        expiresIn,
        refreshExpiresIn,
        recoveryCodeUsed,
        remainingRecoveryCodes);
  }

  LoginResponse withRecoveryCodes(boolean used, int remaining) {
    return new LoginResponse(
        accessToken, refreshToken, tokenType, expiresIn, refreshExpiresIn, used, remaining);
  }
}
