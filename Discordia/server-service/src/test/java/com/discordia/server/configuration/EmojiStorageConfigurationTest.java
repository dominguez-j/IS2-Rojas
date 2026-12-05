package com.discordia.server.configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.auth.oauth2.IdentityPoolCredentials;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class EmojiStorageConfigurationTest {

  private static final String PROVIDER =
      "//iam.googleapis.com/projects/1/locations/global/workloadIdentityPools/azure/providers/p";

  private static GcpFederationProperties federation(String endpoint, String header) {
    return new GcpFederationProperties(
        PROVIDER, "api://recurso", "client-123", endpoint, header, null, Duration.ofSeconds(2));
  }

  @Test
  void shouldBuildFederatedCredentialsForTheWorkloadIdentityProvider() {
    var credentials =
        EmojiStorageConfiguration.federatedCredentials(
            federation("http://localhost:1/msi/token", "header"), JsonMapper.builder().build());

    assertThat(credentials).isInstanceOf(IdentityPoolCredentials.class);
    var federated = (IdentityPoolCredentials) credentials;
    assertThat(federated.getAudience()).isEqualTo(PROVIDER);
    assertThat(federated.getSubjectTokenType()).isEqualTo("urn:ietf:params:oauth:token-type:jwt");
    assertThat(federated.getTokenUrl()).isEqualTo("https://sts.googleapis.com/v1/token");
    assertThat(federated.getScopes())
        .containsExactly("https://www.googleapis.com/auth/cloud-platform");
  }

  @Test
  void shouldNameTheMissingVariableWhenTheManagedIdentityIsNotAssigned() {
    assertThatThrownBy(
            () ->
                EmojiStorageConfiguration.federatedCredentials(
                    federation("", ""), JsonMapper.builder().build()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("IDENTITY_ENDPOINT");
  }

  @Test
  void shouldUseApplicationDefaultCredentialsWithoutAProvider() {
    var properties = new GcpFederationProperties(null, null, null, null, null, null, null);

    assertThat(properties.enabled()).isFalse();
    assertThat(properties.stsUri()).isEqualTo("https://sts.googleapis.com/v1/token");
  }
}
