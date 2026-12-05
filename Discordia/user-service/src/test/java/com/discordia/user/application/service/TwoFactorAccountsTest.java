package com.discordia.user.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TwoFactorAccountsTest {

  @Test
  void shouldNormalizeRecoveryCodesTheWayUsersTypeThem() {
    assertThat(TwoFactorAccounts.normalizeRecoveryCode("k7mq-2xpd")).hasValue("k7mq-2xpd");
    assertThat(TwoFactorAccounts.normalizeRecoveryCode(" K7MQ 2XPD ")).hasValue("k7mq-2xpd");
    assertThat(TwoFactorAccounts.normalizeRecoveryCode("k7mq2xpd")).hasValue("k7mq-2xpd");
  }

  @Test
  void shouldRejectValuesThatAreNotRecoveryCodes() {
    assertThat(TwoFactorAccounts.normalizeRecoveryCode("k7mq-2xp")).isEmpty();
    assertThat(TwoFactorAccounts.normalizeRecoveryCode("k7mq-2xpd-9")).isEmpty();
    assertThat(TwoFactorAccounts.normalizeRecoveryCode("k7m!-2xpd")).isEmpty();
    assertThat(TwoFactorAccounts.normalizeRecoveryCode(null)).isEmpty();
  }
}
