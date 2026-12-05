package com.discordia.user.application.result;

/** Secreto en claro que el dispositivo guarda para ingresar con PIN; solo se entrega una vez. */
public record DevicePinRegistration(String deviceId, String deviceSecret) {
  @Override
  public String toString() {
    return "DevicePinRegistration[deviceId=" + deviceId + "]";
  }
}
