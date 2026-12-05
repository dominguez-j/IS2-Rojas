package com.discordia.gateway.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.reactive.function.client.WebClient;

class CloudRunIdentityConfigurationTest {
  private final CloudRunIdentityConfiguration configuration = new CloudRunIdentityConfiguration();
  private final MockEnvironment environment = new MockEnvironment();
  private final WebClient client = WebClient.create();

  @Test
  void usesMetadataByDefaultAndIgnoresFederationSettingsWithIamDisabled() {
    assertThat(configuration.serviceIdentityTokenProvider(environment, client))
        .isInstanceOf(CloudRunMetadataIdentityTokenProvider.class);
    environment.withProperty("NOTIFICATIONS_CLOUD_RUN_IDENTITY_PROVIDER", "azure-federation");
    assertThat(configuration.serviceIdentityTokenProvider(environment, client))
        .isInstanceOf(CloudRunMetadataIdentityTokenProvider.class);
  }

  @Test
  void rejectsUnknownModesAndMissingSettingsWhenIamIsEnabled() {
    environment
        .withProperty("NOTIFICATIONS_CLOUD_RUN_IAM_ENABLED", "true")
        .withProperty("NOTIFICATIONS_CLOUD_RUN_IDENTITY_PROVIDER", "unknown");
    assertThatThrownBy(() -> configuration.serviceIdentityTokenProvider(environment, client))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageEndingWith("NOTIFICATIONS_CLOUD_RUN_IDENTITY_PROVIDER");

    environment.withProperty("NOTIFICATIONS_CLOUD_RUN_IDENTITY_PROVIDER", "azure-federation");
    assertThatThrownBy(() -> configuration.serviceIdentityTokenProvider(environment, client))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageEndingWith("IDENTITY_ENDPOINT");

    environment
        .withProperty("IDENTITY_ENDPOINT", "http://localhost/identity")
        .withProperty("IDENTITY_HEADER", "synthetic-platform-value")
        .withProperty("AZURE_FEDERATION_MANAGED_IDENTITY_CLIENT_ID", "synthetic-invalid-client-id");
    assertThatThrownBy(() -> configuration.serviceIdentityTokenProvider(environment, client))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageEndingWith("AZURE_FEDERATION_MANAGED_IDENTITY_CLIENT_ID")
        .hasMessageNotContaining("synthetic-platform-value")
        .hasMessageNotContaining("synthetic-invalid-client-id");
  }

  @Test
  void enablesFederationForAttachmentsWithoutEnablingNotifications() {
    environment
        .withProperty("BIS_DOWNLOAD_ROUTE_ENABLED", "true")
        .withProperty("CLOUD_RUN_IDENTITY_PROVIDER", "azure-federation")
        .withProperty("NOTIFICATIONS_CLOUD_RUN_IDENTITY_PROVIDER", "gcp-metadata")
        .withProperty("IDENTITY_ENDPOINT", "http://localhost/identity")
        .withProperty("IDENTITY_HEADER", "synthetic-platform-value")
        .withProperty(
            "AZURE_FEDERATION_MANAGED_IDENTITY_CLIENT_ID", "12345678-1234-1234-1234-123456789abc")
        .withProperty("AZURE_FEDERATION_TOKEN_RESOURCE", "api://gateway")
        .withProperty(
            "GOOGLE_FEDERATION_PROVIDER_RESOURCE",
            "projects/123/locations/global/workloadIdentityPools/pool/providers/azure")
        .withProperty("GOOGLE_FEDERATION_SERVICE_ACCOUNT", "gateway@demo.iam.gserviceaccount.com");

    assertThat(configuration.serviceIdentityTokenProvider(environment, client))
        .isInstanceOf(AzureFederatedIdentityTokenProvider.class);
  }
}
