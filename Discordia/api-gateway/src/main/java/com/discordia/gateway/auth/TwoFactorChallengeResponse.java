package com.discordia.gateway.auth;

/**
 * La contraseña fue correcta pero falta el segundo factor. {@code challengeToken} identifica este
 * intento de login en {@code POST /auth/two-factor}; no es una sesión ni da acceso a nada más.
 */
public record TwoFactorChallengeResponse(
    boolean twoFactorRequired, String challengeToken, long expiresIn) implements LoginResult {

  TwoFactorChallengeResponse(String challengeToken, long expiresIn) {
    this(true, challengeToken, expiresIn);
  }

  @Override
  public String toString() {
    return "TwoFactorChallengeResponse[expiresIn=" + expiresIn + "]";
  }
}
