package com.discordia.user.configuration.avatar;

import com.discordia.user.adapter.out.storage.LocalAvatarSignedUrlProvider;
import com.discordia.user.adapter.out.storage.LocalAvatarStorage;
import com.discordia.user.adapter.out.storage.LocalAvatarThumbnailGenerator;
import com.discordia.user.application.port.out.SignedUrlProvider;
import java.net.URI;
import java.nio.file.Path;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "avatar-local.enabled", havingValue = "true")
@EnableConfigurationProperties(AvatarLocalProperties.class)
public class AvatarLocalConfiguration {
  @Bean
  LocalAvatarStorage localAvatarStorage(AvatarLocalProperties properties) {
    if (properties.storageDir() == null || properties.storageDir().isBlank()) {
      throw new IllegalStateException("AVATAR_LOCAL_STORAGE_DIR is required");
    }
    return new LocalAvatarStorage(Path.of(properties.storageDir()));
  }

  @Bean
  LocalAvatarThumbnailGenerator localAvatarThumbnailGenerator() {
    return new LocalAvatarThumbnailGenerator();
  }

  @Bean
  SignedUrlProvider localAvatarSignedUrlProvider(AvatarLocalProperties properties, Clock clock) {
    if (properties.publicBaseUrl() == null || properties.publicBaseUrl().isBlank()) {
      throw new IllegalStateException("AVATAR_LOCAL_PUBLIC_BASE_URL is required");
    }
    var uri = URI.create(properties.publicBaseUrl());
    if (uri.getScheme() == null || uri.getHost() == null) {
      throw new IllegalStateException("AVATAR_LOCAL_PUBLIC_BASE_URL must be an absolute URL");
    }
    if (properties.maxBytes() != null && properties.maxBytes() < 1) {
      throw new IllegalStateException("AVATAR_LOCAL_MAX_BYTES must be positive");
    }
    return new LocalAvatarSignedUrlProvider(properties.publicBaseUrl(), clock);
  }
}
