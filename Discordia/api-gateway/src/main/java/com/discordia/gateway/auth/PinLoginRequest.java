package com.discordia.gateway.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PinLoginRequest(
    @NotBlank @Size(max = 64) String deviceId,
    @NotBlank @Size(max = 128) String deviceSecret,
    @NotBlank @Size(max = 12) String pin) {
  @Override
  public String toString() {
    return "PinLoginRequest[deviceId=" + deviceId + "]";
  }
}
