package com.discordia.server.configuration;

import com.discordia.server.adapter.out.storage.AzureManagedIdentityTokenSupplier;
import com.discordia.server.adapter.out.storage.GcsEmojiImageStorage;
import com.discordia.server.application.port.out.EmojiImageStoragePort;
import com.google.auth.ServiceAccountSigner;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.auth.oauth2.IdentityPoolCredentials;
import com.google.auth.oauth2.ImpersonatedCredentials;
import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageOptions;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.http.HttpClient;
import java.time.Clock;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import tools.jackson.databind.ObjectMapper;

@Configuration
public class EmojiStorageConfiguration {

  private static final String CLOUD_PLATFORM_SCOPE =
      "https://www.googleapis.com/auth/cloud-platform";
  private static final int SIGNER_CREDENTIAL_TTL_SECONDS = 3600;

  private static final String JWT_TOKEN_TYPE = "urn:ietf:params:oauth:token-type:jwt";

  /**
   * Lazy para que el arranque y los tests no necesiten credenciales de Google: se arman recién en
   * la primera firma. En Cloud Run son las Application Default Credentials; en Azure, la identidad
   * administrada federada en Google, porque ahí no hay credenciales de Google por defecto.
   */
  @Bean
  @Lazy
  GoogleCredentials emojiCredentials(GcpFederationProperties federation, ObjectMapper json) {
    if (federation.enabled()) {
      return federatedCredentials(federation, json);
    }
    try {
      return GoogleCredentials.getApplicationDefault();
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }

  static GoogleCredentials federatedCredentials(
      GcpFederationProperties federation, ObjectMapper json) {
    federation.requireComplete();
    var http = HttpClient.newBuilder().connectTimeout(federation.requestTimeout()).build();
    var azureToken =
        new AzureManagedIdentityTokenSupplier(
            http,
            json,
            federation.identityEndpoint(),
            federation.identityHeader(),
            federation.azureResource(),
            federation.azureClientId(),
            federation.requestTimeout());
    return IdentityPoolCredentials.newBuilder()
        .setSubjectTokenSupplier(azureToken)
        .setAudience(federation.workloadIdentityProvider())
        .setSubjectTokenType(JWT_TOKEN_TYPE)
        .setTokenUrl(federation.stsUri())
        .setScopes(List.of(CLOUD_PLATFORM_SCOPE))
        .build();
  }

  @Bean
  @Lazy
  Storage emojiStorage(GoogleCredentials emojiCredentials) {
    return StorageOptions.newBuilder().setCredentials(emojiCredentials).build().getService();
  }

  /** Firma impersonando la cuenta de servicio, como las URLs de avatares: sin claves en disco. */
  @Bean
  @Lazy
  ServiceAccountSigner emojiSigner(
      GoogleCredentials emojiCredentials, EmojiStorageProperties properties) {
    return ImpersonatedCredentials.create(
        emojiCredentials,
        properties.signerServiceAccount(),
        null,
        List.of(CLOUD_PLATFORM_SCOPE),
        SIGNER_CREDENTIAL_TTL_SECONDS);
  }

  @Bean
  EmojiImageStoragePort emojiImageStorage(
      ObjectProvider<Storage> emojiStorage,
      ObjectProvider<ServiceAccountSigner> emojiSigner,
      EmojiStorageProperties properties,
      Clock clock) {
    return new GcsEmojiImageStorage(
        emojiStorage::getObject, emojiSigner::getObject, properties, clock);
  }
}
