package com.discordia.user.configuration.avatar;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.user.adapter.out.http.FilesServiceSignedUrlProvider;
import com.discordia.user.application.port.out.SignedUrlProvider;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class AvatarSigningConfigurationTest {
  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withUserConfiguration(AvatarSigningConfiguration.class, JsonConfiguration.class);

  @Test
  void wiresTheFilesServiceProviderInRemoteMode() {
    runner
        .withPropertyValues(
            "avatar.signing.mode=files-service",
            "avatar.files-service.uri=https://files.example",
            "avatar.federated-identity.azure-resource=api://AzureADTokenExchange",
            "avatar.federated-identity.gcp-workload-identity-provider=//iam.googleapis.com/projects/1/locations/global/workloadIdentityPools/pool/providers/provider",
            "avatar.federated-identity.gcp-service-account=user-service@example.iam.gserviceaccount.com",
            "avatar.federated-identity.sts-uri=https://sts.googleapis.com/v1/token",
            "avatar.federated-identity.iam-credentials-uri=https://iamcredentials.googleapis.com/v1",
            "IDENTITY_ENDPOINT=http://localhost/identity",
            "IDENTITY_HEADER=identity-secret")
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              assertThat(context.getBean(SignedUrlProvider.class))
                  .isInstanceOf(FilesServiceSignedUrlProvider.class);
            });
  }

  @Test
  void rejectsAnIncompleteRemoteConfiguration() {
    runner
        .withPropertyValues(
            "avatar.signing.mode=files-service",
            "avatar.federated-identity.azure-resource=api://AzureADTokenExchange",
            "avatar.federated-identity.gcp-workload-identity-provider=//iam.googleapis.com/projects/1/locations/global/workloadIdentityPools/pool/providers/provider",
            "avatar.federated-identity.gcp-service-account=user-service@example.iam.gserviceaccount.com",
            "avatar.federated-identity.sts-uri=https://sts.googleapis.com/v1/token",
            "avatar.federated-identity.iam-credentials-uri=https://iamcredentials.googleapis.com/v1",
            "IDENTITY_ENDPOINT=http://localhost/identity",
            "IDENTITY_HEADER=identity-secret")
        .run(context -> assertThat(context).hasFailed());
  }

  @Test
  void rejectsAnUnknownMode() {
    runner
        .withPropertyValues("avatar.signing.mode=unknown")
        .run(context -> assertThat(context).hasFailed());
  }

  @Configuration(proxyBeanMethods = false)
  static class JsonConfiguration {
    @Bean
    ObjectMapper objectMapper() {
      return JsonMapper.builder().build();
    }
  }
}
