package com.discordia.user.configuration.avatar;

import static com.discordia.user.AvatarVaultTestFixtures.avatarVault;
import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.user.application.port.out.SignedUrlProvider;
import com.discordia.user.configuration.TimeConfiguration;
import com.discordia.user.configuration.secrets.SecretVaultConfiguration;
import com.google.auth.oauth2.AccessToken;
import com.google.auth.oauth2.GoogleCredentials;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class GcsConfigurationTest {
  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withUserConfiguration(
              GcsConfiguration.class, TimeConfiguration.class, SecretVaultConfiguration.class);

  @Test
  void startsWithoutResolvingGoogleCredentials() {
    runner
        .withPropertyValues(
            "gcs.pending-bucket=test-pending",
            "gcs.validated-bucket=test-valid",
            "gcs.signer-service-account=signer@example.iam.gserviceaccount.com")
        .run(
            context -> {
              assertThat(context).hasNotFailed().hasSingleBean(SignedUrlProvider.class);
              assertThat(context.getBeanFactory().containsSingleton("gcsCredentials")).isFalse();
              assertThat(context.getBeanFactory().containsSingleton("avatarStorage")).isFalse();
              assertThat(context.getBeanFactory().containsSingleton("avatarSigner")).isFalse();
            });
  }

  @Test
  void rejectsMissingBucketConfiguration() {
    runner.run(context -> assertThat(context).hasFailed());
  }

  @Test
  void buildsStorageAndRemoteSignerWithConfiguredAccount() {
    var configuration = new GcsConfiguration();
    var credentials = GoogleCredentials.create(new AccessToken("test-only", null));
    var secrets = avatarVault();
    assertThat(configuration.avatarStorage(credentials)).isNotNull();
    assertThat(configuration.avatarSigner(credentials, secrets).getAccount())
        .isEqualTo(secrets.signerServiceAccount());
  }
}
