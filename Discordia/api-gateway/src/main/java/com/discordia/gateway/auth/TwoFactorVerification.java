package com.discordia.gateway.auth;

/** Respuesta de users-service al verificar el segundo factor. */
public record TwoFactorVerification(
    String username, PlatformRole role, boolean recoveryCodeUsed, int remainingRecoveryCodes) {

  public TwoFactorVerification {
    if (role == null) {
      role = PlatformRole.USER;
    }
  }

  public VerifiedUser user() {
    return new VerifiedUser(username, role);
  }
}
