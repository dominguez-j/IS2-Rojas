package com.discordia.bis.configuration.avatarUrl;

import com.discordia.bis.adapter.out.storage.GcsAvatarUrlSigner;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.configuration.exception.InvalidWorkerConfiguration;
import com.google.auth.ServiceAccountSigner;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.auth.oauth2.ImpersonatedCredentials;
import com.google.cloud.storage.Storage;
import java.util.List;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "bis.avatar-url.enabled", havingValue = "true")
class AvatarUrlStorageConfiguration {
  @Bean
  ServiceAccountSigner avatarUrlServiceAccountSigner(Storage storage, ConfigVault config) {
    if (!(storage.getOptions().getCredentials() instanceof GoogleCredentials google)
        || !config.avatarUrlSigner().endsWith(".iam.gserviceaccount.com")) {
      throw new InvalidWorkerConfiguration();
    }
    return ImpersonatedCredentials.create(
        google,
        config.avatarUrlSigner(),
        List.of(),
        List.of("https://www.googleapis.com/auth/cloud-platform"),
        600);
  }

  @Bean
  GcsAvatarUrlSigner avatarUrlSigner(
      Storage storage,
      @Qualifier("avatarUrlServiceAccountSigner") ServiceAccountSigner signer,
      ConfigVault config) {
    return new GcsAvatarUrlSigner(storage, signer, config);
  }
}
