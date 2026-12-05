package com.discordia.user.configuration.secrets;

import com.discordia.user.configuration.avatar.GcsProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({
  GcsProperties.class,
  AvatarConfigProperties.class,
  RabbitSecretProperties.class
})
public class SecretVaultConfiguration {
  @Bean
  AvatarConfigVault avatarConfigVault(GcsProperties gcs, AvatarConfigProperties avatar) {
    return new EnvironmentAvatarConfigVault(gcs, avatar);
  }

  @Bean
  AvatarSecretVault avatarSecretVault() {
    return new EnvironmentAvatarSecretVault();
  }

  @Bean
  RabbitSecretVault rabbitSecretVault(RabbitSecretProperties rabbit) {
    return new EnvironmentRabbitSecretVault(rabbit);
  }
}
