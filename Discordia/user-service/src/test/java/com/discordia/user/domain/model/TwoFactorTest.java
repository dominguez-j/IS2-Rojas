package com.discordia.user.domain.model;

import static com.discordia.user.TestUsernames.TEST_USER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class TwoFactorTest {

  private static final Instant NOW = Instant.parse("2026-10-09T12:00:00Z");

  @Test
  void shouldStartPendingUntilConfirmed() {
    TwoFactor pending = TwoFactor.pending(TEST_USER, "cipher", NOW);

    assertThat(pending.enabled()).isFalse();
    TwoFactor enabled = pending.enable(100L, NOW);
    assertThat(enabled.enabled()).isTrue();
    assertThat(enabled.enabledAt()).isEqualTo(NOW);
    assertThat(enabled.lastUsedStep()).isEqualTo(100L);
  }

  @Test
  void shouldRejectCodesFromTheLastUsedWindowOrEarlier() {
    TwoFactor enabled = TwoFactor.pending(TEST_USER, "cipher", NOW).enable(100L, NOW);

    assertThat(enabled.acceptsStep(99L)).isFalse();
    assertThat(enabled.acceptsStep(100L)).isFalse();
    assertThat(enabled.acceptsStep(101L)).isTrue();
    assertThat(enabled.registerUsedStep(101L, NOW).acceptsStep(101L)).isFalse();
  }

  @Test
  void shouldOnlyRestartAPendingSetup() {
    TwoFactor restarted = TwoFactor.pending(TEST_USER, "old", NOW).restart("new", NOW);
    assertThat(restarted.secretCiphertext()).isEqualTo("new");

    TwoFactor enabled = restarted.enable(1L, NOW);
    assertThatThrownBy(() -> enabled.restart("other", NOW))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void shouldNotExposeTheSecretInToString() {
    assertThat(TwoFactor.pending(TEST_USER, "cipher-value", NOW).toString())
        .doesNotContain("cipher-value");
  }

  @Test
  void recoveryCodeShouldOnlyBeUsedOnce() {
    RecoveryCode code = RecoveryCode.issue(TEST_USER, "hash", NOW);

    RecoveryCode used = code.use(NOW);
    assertThat(used.isUsed()).isTrue();
    assertThatThrownBy(() -> used.use(NOW)).isInstanceOf(IllegalStateException.class);
  }
}
