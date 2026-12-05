package com.discordia.server.adapter.out.persistence.invitation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "server_invitations")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class ServerInvitationEntity {
  @Id
  @Column(name = "invitation_id")
  private UUID invitationId;

  @Column(name = "server_id", nullable = false)
  private UUID serverId;

  @Column(name = "token_hash", nullable = false, unique = true, length = 64)
  private String tokenHash;

  @Column(name = "created_by", nullable = false, length = 22)
  private String createdBy;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "expires_at")
  private Instant expiresAt;

  @Column(name = "max_uses")
  private Integer maxUses;

  @Column(name = "use_count", nullable = false)
  private int useCount;

  @Column(name = "revoked_at")
  private Instant revokedAt;
}
