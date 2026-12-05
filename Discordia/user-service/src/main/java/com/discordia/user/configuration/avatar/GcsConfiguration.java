package com.discordia.user.configuration.avatar;

import static com.discordia.user.domain.contract.AvatarContractVault.*;

import com.discordia.user.adapter.out.storage.GcsSignedUrlProvider;
import com.discordia.user.application.port.out.SignedUrlProvider;
import com.discordia.user.configuration.secrets.AvatarConfigVault;
import com.google.auth.ServiceAccountSigner;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.auth.oauth2.ImpersonatedCredentials;
import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageOptions;
import java.io.IOException;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

@Configuration
@EnableConfigurationProperties(GcsProperties.class)
public class GcsConfiguration {
  @Bean
  @Lazy
  GoogleCredentials gcsCredentials(
      com.discordia.user.configuration.secrets.AvatarSecretVault secrets) throws IOException {
    return secrets.googleCredentials();
  }

  @Bean
  @Lazy
  Storage avatarStorage(GoogleCredentials gcsCredentials) {
    return StorageOptions.newBuilder().setCredentials(gcsCredentials).build().getService();
  }

  @Bean
  @Lazy
  ServiceAccountSigner avatarSigner(GoogleCredentials gcsCredentials, AvatarConfigVault secrets) {
    return ImpersonatedCredentials.create(
        gcsCredentials,
        secrets.signerServiceAccount(),
        null,
        List.of(GOOGLE_SCOPE),
        secrets.signerCredentialTtlSeconds());
  }

  @Configuration(proxyBeanMethods = false)
  @ConditionalOnProperty(name = "avatar.signing.mode", havingValue = "local", matchIfMissing = true)
  static class LocalSigningConfiguration {
    @Bean
    @ConditionalOnProperty(
        name = "avatar-local.enabled",
        havingValue = "false",
        matchIfMissing = true)
    SignedUrlProvider signedUrlProvider(
        @Lazy Storage avatarStorage,
        @Lazy ServiceAccountSigner avatarSigner,
        AvatarConfigVault secrets) {
      if (blank(secrets.pendingBucket())
          || blank(secrets.validatedBucket())
          || blank(secrets.signerServiceAccount())) {
        throw new IllegalStateException("Local GCS signing configuration is incomplete");
      }
      return new GcsSignedUrlProvider(avatarStorage, avatarSigner, secrets);
    }

    private static boolean blank(String value) {
      return value == null || value.isBlank();
    }
  }
}
