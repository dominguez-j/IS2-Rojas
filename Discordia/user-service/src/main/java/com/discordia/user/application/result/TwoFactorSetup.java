package com.discordia.user.application.result;

/** Secreto pendiente de confirmar, en base32 y como URI para el QR. */
public record TwoFactorSetup(String secret, String otpauthUri) {
  @Override
  public String toString() {
    return "TwoFactorSetup[]";
  }
}
