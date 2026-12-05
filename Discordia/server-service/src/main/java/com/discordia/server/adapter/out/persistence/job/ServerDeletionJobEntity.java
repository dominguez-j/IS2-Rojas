package com.discordia.server.adapter.out.persistence.job;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "server_deletion_jobs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ServerDeletionJobEntity {

  @Id
  @Column(name = "job_id")
  private UUID jobId;

  @Column(name = "server_id", nullable = false, unique = true)
  private UUID serverId;

  @Column(name = "requested_by", nullable = false, length = 22)
  private String requestedBy;

  @Column(name = "requested_at", nullable = false)
  private Instant requestedAt;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false, length = 16)
  private ServerDeletionJobStatus status;

  @Column(name = "completed_at")
  private Instant completedAt;

  @Column(name = "owner_token")
  private UUID ownerToken;

  @Column(name = "lease_expires_at")
  private Instant leaseExpiresAt;

  @Column(name = "attempts", nullable = false)
  private int attempts;
}
