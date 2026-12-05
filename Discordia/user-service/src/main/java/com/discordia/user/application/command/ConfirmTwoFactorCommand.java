package com.discordia.user.application.command;

import com.discordia.user.domain.model.valueObject.Username;

public record ConfirmTwoFactorCommand(Username username, String code) {
  @Override
  public String toString() {
    return "ConfirmTwoFactorCommand[username=" + username + "]";
  }
}
