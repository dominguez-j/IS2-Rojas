package com.discordia.bis.configuration.vault;

import com.discordia.bis.application.port.out.SecretVault;
import lombok.Getter;
import lombok.experimental.Accessors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Valores sensibles del mismo origen que la autoconfiguración de Spring; nunca imprimirlos. */
@Component("secretVault")
@Getter
@Accessors(fluent = true)
public final class SecretVaultImpl implements SecretVault {
  @Value("${vault.secret.imagekit-private-key:}")
  private String imagekitPrivateKey;

  @Value("${spring.datasource.url:}")
  private String databaseUrl;

  @Value("${spring.datasource.username:}")
  private String databaseUsername;

  @Value("${spring.datasource.password:}")
  private String databasePassword;

  @Value("${spring.rabbitmq.addresses:}")
  private String brokerAddress;

  @Value("${vault.secret.internal-service:}")
  private String internalServiceSecret;

  @Override
  public String toString() {
    return "SecretVault[redacted]";
  }
}
