package com.discordia.server.adapter.out.persistence.icon;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "server_icon_file_deletions")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ServerIconFileDeletionEntity {

  @Id
  @Column(name = "deletion_id")
  private UUID deletionId;

  @Column(name = "upload_id", nullable = false, unique = true)
  private UUID uploadId;

  @Column(name = "server_id", nullable = false)
  private UUID serverId;

  @Column(nullable = false, length = 40)
  private String reason;

  @Column(name = "not_before", nullable = false)
  private Instant notBefore;

  @Column(name = "request_no", nullable = false)
  private long requestNo;

  @Column(name = "requested_at", nullable = false)
  private Instant requestedAt;

  @Column(name = "completed_at")
  private Instant completedAt;
}
