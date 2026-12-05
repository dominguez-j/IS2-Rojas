package com.discordia.server.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ServerInvitationTest {
  private static final Instant NOW = Instant.parse("2026-09-30T12:00:00Z");

  @Test
  void activeInvitationWithCapacityIsUsable() {
    assertTrue(invitation(NOW.plusSeconds(60), 2, 1, null).isUsableAt(NOW));
  }

  @Test
  void expiredRevokedOrExhaustedInvitationIsNotUsable() {
    assertFalse(invitation(NOW, 2, 1, null).isUsableAt(NOW));
    assertFalse(invitation(null, 1, 1, null).isUsableAt(NOW));
    assertFalse(invitation(null, null, 0, NOW.minusSeconds(1)).isUsableAt(NOW));
  }

  @Test
  void registeringUseReturnsInvitationWithIncrementedCounter() {
    ServerInvitation invitation = invitation(null, 2, 0, null);

    ServerInvitation used = invitation.registerUse();

    assertEquals(1, used.useCount());
    assertEquals(invitation.invitationId(), used.invitationId());
  }

  @Test
  void revokingInvitationMakesItUnusableAndIsIdempotent() {
    ServerInvitation invitation = invitation(null, null, 0, null);

    ServerInvitation revoked = invitation.revokeAt(NOW);

    assertEquals(NOW, revoked.revokedAt());
    assertFalse(revoked.isUsableAt(NOW));
    assertEquals(revoked, revoked.revokeAt(NOW.plusSeconds(1)));
  }

  @Test
  void issuedInvitationStartsUnusedAndExpiresAfterMaxAge() {
    ServerInvitation issued =
        ServerInvitation.issue(
            UUID.randomUUID(), UUID.randomUUID(), "hash", "mateo", NOW, Duration.ofHours(1), 5);

    assertEquals(NOW.plusSeconds(3600), issued.expiresAt());
    assertEquals(5, issued.maxUses());
    assertEquals(0, issued.useCount());
    assertNull(issued.revokedAt());
    assertTrue(issued.isUsableAt(NOW));
  }

  @Test
  void issuedInvitationWithoutLimitsNeverExpiresNorRunsOut() {
    ServerInvitation issued =
        ServerInvitation.issue(
            UUID.randomUUID(), UUID.randomUUID(), "hash", "mateo", NOW, null, null);

    assertNull(issued.expiresAt());
    assertNull(issued.maxUses());
    assertTrue(issued.isUsableAt(NOW.plus(Duration.ofDays(3650))));
  }

  @Test
  void issuingRejectsNonPositiveLimits() {
    UUID id = UUID.randomUUID();
    assertThrows(
        IllegalArgumentException.class,
        () -> ServerInvitation.issue(id, id, "hash", "mateo", NOW, Duration.ZERO, null));
    assertThrows(
        IllegalArgumentException.class,
        () -> ServerInvitation.issue(id, id, "hash", "mateo", NOW, null, 0));
  }

  private ServerInvitation invitation(
      Instant expiresAt, Integer maxUses, int useCount, Instant revokedAt) {
    return new ServerInvitation(
        UUID.randomUUID(),
        UUID.randomUUID(),
        "hash",
        "mateo",
        NOW.minusSeconds(60),
        expiresAt,
        maxUses,
        useCount,
        revokedAt);
  }
}
