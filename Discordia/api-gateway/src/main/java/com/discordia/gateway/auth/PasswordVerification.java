package com.discordia.gateway.auth;

/**
 * Respuesta de users-service al verificar la contraseña. {@code twoFactorRequired} es nullable: una
 * versión de users-service anterior al 2FA no lo envía y el login tiene que seguir funcionando.
 */
public record PasswordVerification(String username, PlatformRole role, Boolean twoFactorRequired) {

  public PasswordVerification {
    if (role == null) {
      role = PlatformRole.USER;
    }
    twoFactorRequired = Boolean.TRUE.equals(twoFactorRequired);
  }

  public VerifiedUser user() {
    return new VerifiedUser(username, role);
  }
}
