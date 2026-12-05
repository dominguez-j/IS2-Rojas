package com.discordia.bis.adapter.out.persistence.entity;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Mapeo JPA de message_attachment_cleanup_recovery. */
@Entity
@Table(name = "message_attachment_cleanup_recovery")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AttachmentCleanupRecoveryEntity {
  @Id private boolean id;

  @Column(name = "next_scan_at")
  private Instant nextScanAt;
}
