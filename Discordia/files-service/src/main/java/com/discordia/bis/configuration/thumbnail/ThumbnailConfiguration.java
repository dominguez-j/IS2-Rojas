package com.discordia.bis.configuration.thumbnail;

import com.discordia.bis.application.port.out.*;
import com.discordia.bis.configuration.exception.InvalidWorkerConfiguration;
import com.google.auth.ServiceAccountSigner;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.auth.oauth2.ImpersonatedCredentials;
import com.google.cloud.storage.Storage;
import io.imagekit.lib.Helper;
import java.net.http.HttpClient;
import java.util.List;
import java.util.concurrent.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

/** Clientes de terceros del flujo, sin lecturas de entorno fuera de los vaults. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "bis.thumbnail.enabled", havingValue = "true")
@Import(ThumbnailDispatchConfiguration.class)
public class ThumbnailConfiguration {
  @Bean
  Helper thumbnailImagekitHelper(SecretVault secrets) {
    if (secrets.imagekitPrivateKey() == null || secrets.imagekitPrivateKey().isBlank())
      throw new InvalidWorkerConfiguration();
    return Helper.create(secrets.imagekitPrivateKey());
  }

  @Bean(destroyMethod = "close")
  HttpClient thumbnailHttpClient(ConfigVault config) {
    return HttpClient.newBuilder()
        .connectTimeout(config.thumbnailHttpTimeout())
        .followRedirects(HttpClient.Redirect.NEVER)
        .build();
  }

  @Bean(destroyMethod = "close")
  ScheduledExecutorService thumbnailReadDeadlineExecutor() {
    var scheduler =
        new ScheduledThreadPoolExecutor(
            1, Thread.ofPlatform().daemon(true).name("bis-thumbnail-read-deadline-", 0).factory());
    scheduler.setRemoveOnCancelPolicy(true);
    return scheduler;
  }

  @Bean
  ServiceAccountSigner thumbnailGoogleSigner(Storage storage, ConfigVault config) {
    var credentials = storage.getOptions().getCredentials();
    if (!(credentials instanceof GoogleCredentials google)) throw new InvalidWorkerConfiguration();
    return ImpersonatedCredentials.create(
        google,
        config.thumbnailSigner(),
        List.of(),
        List.of("https://www.googleapis.com/auth/cloud-platform"),
        600);
  }
}
