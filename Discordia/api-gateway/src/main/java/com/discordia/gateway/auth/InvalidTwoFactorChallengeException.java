package com.discordia.gateway.auth;

/**
 * El desafío no existe, venció, ya se usó o agotó sus intentos: el cliente tiene que volver a
 * ingresar email y contraseña. {@code error} distingue el agotamiento para poder avisarlo.
 */
public class InvalidTwoFactorChallengeException extends RuntimeException {
  static final String INVALID = "two_factor_challenge_invalid";
  static final String ATTEMPTS_EXCEEDED = "two_factor_attempts_exceeded";

  private final String error;

  InvalidTwoFactorChallengeException(String error) {
    this.error = error;
  }

  public String error() {
    return error;
  }
}
