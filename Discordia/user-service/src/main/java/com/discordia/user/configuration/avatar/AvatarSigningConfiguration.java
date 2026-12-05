package com.discordia.user.configuration.avatar;

import com.discordia.user.adapter.out.http.FilesServiceHttpClient;
import com.discordia.user.adapter.out.http.FilesServiceSignedUrlProvider;
import com.discordia.user.adapter.out.identity.AzureFederatedIdentityTokenProvider;
import com.discordia.user.application.port.out.ServiceIdentityTokenProvider;
import com.discordia.user.application.port.out.SignedUrlProvider;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.ObjectMapper;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({FilesServiceProperties.class, FederatedIdentityProperties.class})
public class AvatarSigningConfiguration {
  private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(5);
  private static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(2);

  public AvatarSigningConfiguration(
      @Value("${avatar.signing.mode:local}") String mode,
      @Value("${avatar-local.enabled:false}") boolean localAvatarEnabled) {
    if (!Set.of("local", "files-service").contains(mode)) {
      throw new IllegalStateException(
          "Invalid avatar signing configuration: unknown avatar.signing.mode");
    }
    if (localAvatarEnabled && !"local".equals(mode)) {
      throw new IllegalStateException(
          "Invalid avatar signing configuration: avatar-local requires local mode");
    }
  }

  @Bean
  @ConditionalOnProperty(name = "avatar.signing.mode", havingValue = "files-service")
  HttpClient avatarFilesServiceHttpClient(FilesServiceProperties properties) {
    return HttpClient.newBuilder()
        .connectTimeout(timeout(properties.connectTimeout(), DEFAULT_CONNECT_TIMEOUT))
        .followRedirects(HttpClient.Redirect.NEVER)
        .build();
  }

  @Bean
  @ConditionalOnProperty(name = "avatar.signing.mode", havingValue = "files-service")
  ServiceIdentityTokenProvider serviceIdentityTokenProvider(
      FilesServiceProperties filesService,
      FederatedIdentityProperties identity,
      HttpClient avatarFilesServiceHttpClient,
      ObjectMapper json,
      @Value("${IDENTITY_ENDPOINT:}") String identityEndpoint,
      @Value("${IDENTITY_HEADER:}") String identityHeader) {
    require(!identityEndpoint.isBlank(), "IDENTITY_ENDPOINT is required");
    require(!identityHeader.isBlank(), "IDENTITY_HEADER is required");
    require(!filesServiceUri(filesService).isBlank(), "FILES_SERVICE_URI is required");
    require(identity != null, "Federated identity configuration is required");
    requireText(identity.azureResource(), "AZURE_FEDERATED_TOKEN_RESOURCE");
    requireText(identity.gcpWorkloadIdentityProvider(), "GCP_WORKLOAD_IDENTITY_PROVIDER");
    requireText(identity.gcpServiceAccount(), "GCP_SERVICE_ACCOUNT");
    require(
        identity.gcpServiceAccount().endsWith(".iam.gserviceaccount.com"),
        "GCP_SERVICE_ACCOUNT must be a service account email");
    return new AzureFederatedIdentityTokenProvider(
        avatarFilesServiceHttpClient,
        json,
        URI.create(identityEndpoint),
        identityHeader,
        identity.azureClientId(),
        identity.azureResource(),
        httpsUri(identity.stsUri(), "GOOGLE_STS_URI"),
        httpsUri(identity.iamCredentialsUri(), "GOOGLE_IAM_CREDENTIALS_URI"),
        identity.gcpWorkloadIdentityProvider(),
        identity.gcpServiceAccount(),
        timeout(identity.requestTimeout(), DEFAULT_TIMEOUT));
  }

  @Bean
  @ConditionalOnProperty(name = "avatar.signing.mode", havingValue = "files-service")
  FilesServiceHttpClient filesServiceHttpClient(
      FilesServiceProperties properties,
      HttpClient avatarFilesServiceHttpClient,
      ObjectMapper json,
      ServiceIdentityTokenProvider identity) {
    var base = origin(filesServiceUri(properties));
    var audience = audience(properties, base);
    return new FilesServiceHttpClient(
        base,
        audience,
        avatarFilesServiceHttpClient,
        json,
        identity,
        timeout(properties.requestTimeout(), DEFAULT_TIMEOUT),
        attempts(properties.uploadAttempts()));
  }

  @Bean
  @ConditionalOnProperty(name = "avatar.signing.mode", havingValue = "files-service")
  SignedUrlProvider filesServiceSignedUrlProvider(FilesServiceHttpClient client) {
    return new FilesServiceSignedUrlProvider(client);
  }

  private static String filesServiceUri(FilesServiceProperties properties) {
    return properties == null || properties.uri() == null ? "" : properties.uri().strip();
  }

  private static URI origin(String value) {
    require(!value.isBlank(), "FILES_SERVICE_URI is required");
    var uri = URI.create(value);
    require(
        "https".equals(uri.getScheme())
            && uri.getHost() != null
            && uri.getRawUserInfo() == null
            && uri.getRawQuery() == null
            && uri.getRawFragment() == null
            && ("".equals(uri.getRawPath()) || "/".equals(uri.getRawPath())),
        "FILES_SERVICE_URI must be an HTTPS origin");
    return URI.create("https://" + uri.getRawAuthority());
  }

  private static URI audience(FilesServiceProperties properties, URI origin) {
    if (properties == null || properties.audience() == null || properties.audience().isBlank()) {
      return origin;
    }
    return origin(properties.audience());
  }

  private static URI httpsUri(String value, String name) {
    requireText(value, name);
    var uri = URI.create(value);
    require("https".equals(uri.getScheme()) && uri.getHost() != null, name + " must be HTTPS");
    return uri;
  }

  private static Duration timeout(Duration value, Duration fallback) {
    var resolved = value == null ? fallback : value;
    require(
        !resolved.isNegative() && !resolved.isZero(), "Avatar signing timeout must be positive");
    return resolved;
  }

  private static int attempts(Integer value) {
    int attempts = value == null ? 2 : value;
    require(attempts >= 1 && attempts <= 3, "Avatar signing attempts must be between 1 and 3");
    return attempts;
  }

  private static void requireText(String value, String name) {
    require(value != null && !value.isBlank(), name + " is required");
  }

  private static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException("Invalid avatar signing configuration: " + message);
  }
}
