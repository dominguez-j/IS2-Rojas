package com.discordia.user.configuration.secrets;

/** Clave con la que se cifran los secretos TOTP y emisor que muestran las apps autenticadoras. */
public interface TwoFactorSecretVault {
  /** Clave AES-256: exactamente 32 bytes. */
  byte[] encryptionKey();

  String issuer();
}
