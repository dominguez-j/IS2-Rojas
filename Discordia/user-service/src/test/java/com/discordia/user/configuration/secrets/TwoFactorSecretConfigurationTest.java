package com.discordia.user.configuration.secrets;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class TwoFactorSecretConfigurationTest {
  private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner().withUserConfiguration(TwoFactorSecretConfiguration.class);

  @Test
  void shouldExposeTheKeyAndDefaultIssuer() {
    runner
        .withPropertyValues("two-factor.encryption-key=" + KEY)
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              TwoFactorSecretVault vault = context.getBean(TwoFactorSecretVault.class);
              assertThat(vault.encryptionKey()).hasSize(32);
              assertThat(vault.issuer()).isEqualTo("Discordia");
            });
  }

  @Test
  void shouldFailToStartWithoutKey() {
    runner.run(context -> assertThat(context).hasFailed());
  }

  @Test
  void shouldFailToStartWithAKeyThatIsNotAes256() {
    runner
        .withPropertyValues(
            "two-factor.encryption-key=" + Base64.getEncoder().encodeToString(new byte[16]))
        .run(context -> assertThat(context).hasFailed());
    runner
        .withPropertyValues("two-factor.encryption-key=not base64!")
        .run(context -> assertThat(context).hasFailed());
  }
}
