package com.discordia.user.configuration.secrets;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "two-factor")
public record TwoFactorSecretProperties(String encryptionKey, String issuer) {
  @Override
  public String toString() {
    return "TwoFactorSecretProperties[issuer=" + issuer + "]";
  }
}
