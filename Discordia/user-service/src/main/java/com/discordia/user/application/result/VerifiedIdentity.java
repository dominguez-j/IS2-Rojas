package com.discordia.user.application.result;

import com.discordia.user.domain.model.PlatformRole;
import com.discordia.user.domain.model.valueObject.Username;

/**
 * {@code twoFactorRequired} indica que la contraseña fue correcta pero la cuenta tiene segundo
 * factor: el gateway no debe emitir la sesión hasta verificarlo.
 */
public record VerifiedIdentity(
    Username username, PlatformRole platformRole, boolean twoFactorRequired) {
  public VerifiedIdentity(Username username, PlatformRole platformRole) {
    this(username, platformRole, false);
  }

  public VerifiedIdentity(Username username) {
    this(username, PlatformRole.USER);
  }
}
