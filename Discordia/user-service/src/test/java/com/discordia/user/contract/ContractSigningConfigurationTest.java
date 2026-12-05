package com.discordia.user.contract;

import static org.assertj.core.api.Assertions.*;

import com.discordia.user.AvatarVaultTestFixtures;
import com.discordia.user.application.port.out.SignedUrlProvider;
import com.discordia.user.configuration.secrets.AvatarConfigVault;
import com.discordia.user.domain.model.valueObject.AvatarContentType;
import com.discordia.user.domain.model.valueObject.AvatarObject;
import com.discordia.user.domain.model.valueObject.Username;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class ContractSigningConfigurationTest {
  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withUserConfiguration(ContractSigningConfiguration.class)
          .withBean(AvatarConfigVault.class, AvatarVaultTestFixtures::avatarVault);

  @Test
  void signingFixtureIsAbsentOutsideTheExplicitContractProfile() {
    runner.run(context -> assertThat(context).doesNotHaveBean(SignedUrlProvider.class));
  }

  @Test
  void contractProfileReturnsIndependentAttemptsWithoutGoogleCredentials() {
    runner
        .withInitializer(context -> context.getEnvironment().setActiveProfiles("contract"))
        .run(
            context -> {
              var signer = context.getBean(SignedUrlProvider.class);
              var before = Instant.now();
              var first =
                  signer.createAvatarUploadUrl(
                      new Username("testuser"), new AvatarContentType("image/png"));
              var second =
                  signer.createAvatarUploadUrl(
                      new Username("testuser"), new AvatarContentType("image/jpeg"));
              assertThat(first.uploadId()).isNotEqualTo(second.uploadId());
              assertThat(first.bucket()).isEqualTo("test-pending");
              assertThat(first.objectName()).isEqualTo("pending/" + first.uploadId());
              assertThat(first.headers())
                  .containsEntry("Content-Type", "image/png")
                  .containsEntry("x-goog-content-length-range", "1,5000000")
                  .containsEntry("x-goog-if-generation-match", "0");
              assertThat(first.expiresAt())
                  .isBetween(before.plusSeconds(300), Instant.now().plusSeconds(300));
              assertThat(
                      signer
                          .createAvatarDownloadUrl(
                              new AvatarObject("test-validated", "avatars/example", 20))
                          .url())
                  .isEqualTo("https://storage.example.test/avatars/example?generation=20");
            });
  }
}
