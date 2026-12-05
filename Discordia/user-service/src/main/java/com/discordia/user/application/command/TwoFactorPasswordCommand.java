package com.discordia.user.application.command;

import com.discordia.user.domain.model.valueObject.Username;

/** Operación sobre el segundo factor que se confirma reingresando la contraseña. */
public record TwoFactorPasswordCommand(Username username, String password) {
  @Override
  public String toString() {
    return "TwoFactorPasswordCommand[username=" + username + "]";
  }
}
