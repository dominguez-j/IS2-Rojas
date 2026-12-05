package com.discordia.user.application.port.out;

import java.time.Instant;
import java.util.OptionalLong;

/** Algoritmo TOTP (RFC 6238) y generación de códigos de recuperación. */
public interface TwoFactorCodePort {
  /** Secreto aleatorio en base32, el formato que leen las apps autenticadoras. */
  String newSecret();

  /** URI {@code otpauth://} que se codifica en el QR. */
  String provisioningUri(String accountName, String secret);

  /**
   * Ventana de 30 segundos en la que {@code code} es válido para {@code secret}, tolerando una
   * ventana de desfasaje de reloj hacia cada lado. Vacío si no coincide.
   */
  OptionalLong matchingStep(String secret, String code, Instant now);

  /** Código de recuperación con formato {@code xxxx-xxxx}. */
  String newRecoveryCode();
}
