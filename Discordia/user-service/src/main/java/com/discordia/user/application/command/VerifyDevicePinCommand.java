package com.discordia.user.application.command;

public record VerifyDevicePinCommand(String deviceId, String deviceSecret, String pin) {
  @Override
  public String toString() {
    return "VerifyDevicePinCommand[deviceId=" + deviceId + "]";
  }
}
