package com.discordia.user.application.command;

import com.discordia.user.domain.model.valueObject.Username;

public record ConfigureDevicePinCommand(
    Username username, String deviceId, String pin, String password, String twoFactorCode) {
  @Override
  public String toString() {
    return "ConfigureDevicePinCommand[username=" + username + ", deviceId=" + deviceId + "]";
  }
}
