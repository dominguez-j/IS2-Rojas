package com.discordia.server.adapter.out.persistence.ownership;

import com.discordia.server.domain.model.OwnershipTransfer;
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

@Entity
@Table(name = "server_ownership_transfers")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class OwnershipTransferEntity {
  @Id
  @Column(name = "transfer_id")
  private UUID transferId;

  @Column(name = "server_id", nullable = false)
  private UUID serverId;

  @Column(name = "from_username", nullable = false, length = 22)
  private String fromUsername;

  @Column(name = "to_username", nullable = false, length = 22)
  private String toUsername;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false, length = 16)
  private OwnershipTransfer.Status status;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "responded_at")
  private Instant respondedAt;
}
