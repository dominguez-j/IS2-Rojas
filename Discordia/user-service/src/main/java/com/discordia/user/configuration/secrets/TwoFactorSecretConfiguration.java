package com.discordia.user.configuration.secrets;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Separada de {@link SecretVaultConfiguration} porque la clave de 2FA es obligatoria: los contextos
 * que solo necesitan la configuración de avatar o del outbox no tienen por qué definirla.
 */
@Configuration
@EnableConfigurationProperties(TwoFactorSecretProperties.class)
public class TwoFactorSecretConfiguration {
  @Bean
  TwoFactorSecretVault twoFactorSecretVault(TwoFactorSecretProperties properties) {
    return new EnvironmentTwoFactorSecretVault(properties);
  }
}
