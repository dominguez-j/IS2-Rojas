package com.discordia.user.configuration.secrets;

import java.util.Base64;

/**
 * La clave es obligatoria y no tiene valor de desarrollo: si faltara, los secretos quedarían
 * cifrados con una clave conocida. Se valida al construir el bean para que el servicio no arranque
 * mal configurado.
 */
public final class EnvironmentTwoFactorSecretVault implements TwoFactorSecretVault {
  private static final int KEY_BYTES = 32;

  private final byte[] encryptionKey;
  private final String issuer;

  public EnvironmentTwoFactorSecretVault(TwoFactorSecretProperties properties) {
    String encoded = properties.encryptionKey();
    if (encoded == null || encoded.isBlank()) {
      throw new IllegalArgumentException("TWO_FACTOR_ENCRYPTION_KEY es obligatoria");
    }
    byte[] key;
    try {
      key = Base64.getDecoder().decode(encoded.strip());
    } catch (IllegalArgumentException exception) {
      throw new IllegalArgumentException("TWO_FACTOR_ENCRYPTION_KEY debe estar en base64");
    }
    if (key.length != KEY_BYTES) {
      throw new IllegalArgumentException(
          "TWO_FACTOR_ENCRYPTION_KEY debe decodificar a " + KEY_BYTES + " bytes");
    }
    this.encryptionKey = key;
    String configuredIssuer = properties.issuer();
    this.issuer =
        configuredIssuer == null || configuredIssuer.isBlank() ? "Discordia" : configuredIssuer;
  }

  @Override
  public byte[] encryptionKey() {
    return encryptionKey.clone();
  }

  @Override
  public String issuer() {
    return issuer;
  }
}
