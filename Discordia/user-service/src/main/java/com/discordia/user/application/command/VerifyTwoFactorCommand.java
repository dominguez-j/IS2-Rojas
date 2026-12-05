package com.discordia.user.application.command;

import com.discordia.user.domain.model.valueObject.Username;

/** {@code code} es un código TOTP de 6 dígitos o un código de recuperación. */
public record VerifyTwoFactorCommand(Username username, String code) {
  @Override
  public String toString() {
    return "VerifyTwoFactorCommand[username=" + username + "]";
  }
}
