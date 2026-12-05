package com.discordia.gateway.identity;

import java.net.URI;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.web.reactive.function.client.WebClient;

@Configuration(proxyBeanMethods = false)
class CloudRunIdentityConfiguration {
  private static final String PROVIDER = "CLOUD_RUN_IDENTITY_PROVIDER";
  private static final String LEGACY_PROVIDER = "NOTIFICATIONS_CLOUD_RUN_IDENTITY_PROVIDER";

  @Bean
  WebClient federationWebClient() {
    return WebClient.create();
  }

  @Bean
  ServiceIdentityTokenProvider serviceIdentityTokenProvider(
      Environment environment, @Qualifier("federationWebClient") WebClient webClient) {
    var notificationsEnabled =
        environment.getProperty("NOTIFICATIONS_CLOUD_RUN_IAM_ENABLED", Boolean.class, false);
    var attachmentsEnabled =
        environment.getProperty("BIS_DOWNLOAD_ROUTE_ENABLED", Boolean.class, false);
    if (!notificationsEnabled && !attachmentsEnabled) {
      return new CloudRunMetadataIdentityTokenProvider();
    }
    var setting = environment.containsProperty(PROVIDER) ? PROVIDER : LEGACY_PROVIDER;
    return switch (environment.getProperty(setting, "gcp-metadata")) {
      case "gcp-metadata" -> new CloudRunMetadataIdentityTokenProvider();
      case "azure-federation" ->
          new AzureFederatedIdentityTokenProvider(
              webClient,
              uri(environment, "IDENTITY_ENDPOINT", "https?"),
              required(environment, "IDENTITY_HEADER"),
              matches(
                  environment,
                  "AZURE_FEDERATION_MANAGED_IDENTITY_CLIENT_ID",
                  "(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"),
              uri(environment, "AZURE_FEDERATION_TOKEN_RESOURCE", "api|https").toString(),
              matches(
                  environment,
                  "GOOGLE_FEDERATION_PROVIDER_RESOURCE",
                  "projects/[0-9]+/locations/global/workloadIdentityPools/[a-z0-9-]+/providers/[a-z0-9-]+"),
              matches(
                  environment,
                  "GOOGLE_FEDERATION_SERVICE_ACCOUNT",
                  "[a-z0-9-]+@[a-z0-9.-]+[.]gserviceaccount[.]com"));
      default -> throw invalid(setting);
    };
  }

  private static URI uri(Environment environment, String name, String schemes) {
    URI uri;
    try {
      uri = URI.create(required(environment, name));
    } catch (IllegalArgumentException malformed) {
      throw invalid(name);
    }
    if (uri.getScheme() == null
        || !uri.getScheme().matches(schemes)
        || uri.getHost() == null
        || uri.getRawUserInfo() != null
        || uri.getRawFragment() != null
        || uri.getRawQuery() != null) {
      throw invalid(name);
    }
    return uri;
  }

  private static String matches(Environment environment, String name, String pattern) {
    var value = required(environment, name);
    if (!value.matches(pattern)) {
      throw invalid(name);
    }
    return value;
  }

  private static String required(Environment environment, String name) {
    var value = environment.getProperty(name);
    if (value == null || value.isBlank()) {
      throw invalid(name);
    }
    return value;
  }

  private static IllegalArgumentException invalid(String name) {
    return new IllegalArgumentException("Missing or invalid identity setting " + name);
  }
}
