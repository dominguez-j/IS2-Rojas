package com.discordia.bis.adapter.out.persistence.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import lombok.*;

/** Mapeo de upload_control; los modelos del núcleo permanecen independientes de JPA. */
@Entity
@Table(
    name = "upload_control",
    uniqueConstraints =
        @UniqueConstraint(columnNames = {"source_bucket", "source_object", "source_generation"}))
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class UploadControlEntity {
  @Id
  @Column(name = "upload_id", nullable = false)
  private UUID uploadId;

  @Column(name = "source_bucket", nullable = true, columnDefinition = "text")
  private String sourceBucket;

  @Column(name = "source_object", nullable = true, columnDefinition = "text")
  private String sourceObject;

  @Column(name = "source_generation", nullable = true)
  private Long sourceGeneration;

  @Column(name = "deletion_requested_at", nullable = true)
  private Instant deletionRequestedAt;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @PrePersist
  @PreUpdate
  private void normalizeTimes() {
    if (deletionRequestedAt != null)
      deletionRequestedAt = deletionRequestedAt.truncatedTo(ChronoUnit.MICROS);
    if (createdAt != null) createdAt = createdAt.truncatedTo(ChronoUnit.MICROS);
  }
}
