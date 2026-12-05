package com.discordia.bis.adapter.out.persistence.entity;

import com.discordia.bis.application.model.valueObject.PromotionState;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import lombok.*;

/** Mapeo de promotion; los modelos del núcleo permanecen independientes de JPA. */
@Entity
@Table(name = "promotion")
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class PromotionEntity {
  @Id
  @Column(name = "promotion_id", nullable = false)
  private UUID promotionId;

  @Column(name = "upload_id", nullable = false)
  private UUID uploadId;

  @Column(name = "destination_bucket", nullable = false, columnDefinition = "text")
  private String destinationBucket;

  @Column(name = "destination_object", nullable = false, columnDefinition = "text")
  private String destinationObject;

  @Column(name = "destination_generation", nullable = true)
  private Long destinationGeneration;

  @Enumerated(EnumType.STRING)
  @Column(name = "state", nullable = false, columnDefinition = "text")
  private PromotionState state;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @PrePersist
  @PreUpdate
  private void normalizeTimes() {
    if (createdAt != null) createdAt = createdAt.truncatedTo(ChronoUnit.MICROS);
  }

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "upload_id", insertable = false, updatable = false)
  private UploadControlEntity upload;
}
