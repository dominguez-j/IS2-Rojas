package com.discordia.user.domain.model;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.discordia.user.domain.model.valueObject.Username;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PasswordRecoveryTest {
  private static final Instant NOW = Instant.parse("2026-09-30T12:00:00Z");

  @Test
  void tokenIsUsableOnlyBeforeExpiryAndBeforeBeingConsumed() {
    PasswordRecovery recovery = recovery(NOW.plusSeconds(60), null);

    assertTrue(recovery.isUsableAt(NOW));
    assertFalse(recovery.isUsableAt(NOW.plusSeconds(60)));
    assertFalse(recovery.markUsed(NOW).isUsableAt(NOW));
  }

  private PasswordRecovery recovery(Instant expiresAt, Instant usedAt) {
    return new PasswordRecovery(
        UUID.randomUUID(),
        new Username("testuser"),
        "hash",
        NOW.minusSeconds(10),
        expiresAt,
        usedAt);
  }
}
