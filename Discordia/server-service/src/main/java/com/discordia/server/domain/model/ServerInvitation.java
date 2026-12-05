package com.discordia.server.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

public record ServerInvitation(
    UUID invitationId,
    UUID serverId,
    String tokenHash,
    String createdBy,
    Instant createdAt,
    Instant expiresAt,
    Integer maxUses,
    int useCount,
    Instant revokedAt) {

  /**
   * Emite una invitación nueva, sin usos. Un {@code maxAge} nulo significa que no vence y un {@code
   * maxUses} nulo que no tiene límite de usos.
   */
  public static ServerInvitation issue(
      UUID invitationId,
      UUID serverId,
      String tokenHash,
      String createdBy,
      Instant createdAt,
      Duration maxAge,
      Integer maxUses) {
    if (maxAge != null && (maxAge.isZero() || maxAge.isNegative())) {
      throw new IllegalArgumentException("Invitation max age must be positive");
    }
    if (maxUses != null && maxUses <= 0) {
      throw new IllegalArgumentException("Invitation max uses must be positive");
    }
    Instant expiresAt = maxAge == null ? null : createdAt.plus(maxAge);
    return new ServerInvitation(
        invitationId, serverId, tokenHash, createdBy, createdAt, expiresAt, maxUses, 0, null);
  }

  public boolean isUsableAt(Instant now) {
    boolean notExpired = expiresAt == null || now.isBefore(expiresAt);
    boolean hasUses = maxUses == null || useCount < maxUses;
    return revokedAt == null && notExpired && hasUses;
  }

  public ServerInvitation registerUse() {
    return new ServerInvitation(
        invitationId,
        serverId,
        tokenHash,
        createdBy,
        createdAt,
        expiresAt,
        maxUses,
        useCount + 1,
        revokedAt);
  }

  public ServerInvitation revokeAt(Instant now) {
    if (revokedAt != null) {
      return this;
    }
    return new ServerInvitation(
        invitationId, serverId, tokenHash, createdBy, createdAt, expiresAt, maxUses, useCount, now);
  }
}
