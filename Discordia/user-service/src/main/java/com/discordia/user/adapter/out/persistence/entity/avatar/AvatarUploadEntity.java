package com.discordia.user.adapter.out.persistence.entity.avatar;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(
    name = "avatar_uploads",
    uniqueConstraints = {
      @UniqueConstraint(columnNames = {"username", "request_sequence"}),
      @UniqueConstraint(columnNames = {"pending_bucket", "pending_object"})
    })
@Getter
@Setter
@NoArgsConstructor
public class AvatarUploadEntity {
  @Id
  @Column(name = "upload_id")
  private UUID uploadId;

  @Column(nullable = false, length = 22)
  private String username;

  @Column(name = "request_sequence", nullable = false)
  private long requestSequence;

  @Column(name = "content_type", nullable = false, length = 32)
  private String contentType;

  @Column(name = "pending_bucket", nullable = false, length = 222)
  private String pendingBucket;

  @Column(name = "pending_object", nullable = false, length = 1024)
  private String pendingObject;

  @Column(name = "requested_at", nullable = false)
  private Instant requestedAt;

  @Column(name = "url_expires_at", nullable = false)
  private Instant urlExpiresAt;

  @Column(name = "confirmation_deadline", nullable = false)
  private Instant confirmationDeadline;

  private Instant cancelledAt;

  @Column(nullable = false, length = 32)
  private String status;

  @Column(name = "status_reason", length = 200)
  private String statusReason;

  @Column(name = "source_generation")
  private Long sourceGeneration;

  @Column(name = "uploaded_at")
  private Instant uploadedAt;

  @Column(name = "validated_at")
  private Instant validatedAt;

  @Column(name = "validation_outcome", length = 32)
  private String validationOutcome;

  @Column(name = "validated_bucket", length = 222)
  private String validatedBucket;

  @Column(name = "validated_object", length = 1024)
  private String validatedObject;

  @Column(name = "validated_generation")
  private Long validatedGeneration;

  @Column(name = "validated_content_type", length = 32)
  private String validatedContentType;

  @Column(name = "size_bytes")
  private Long sizeBytes;

  @Column(name = "rejection_reason", length = 200)
  private String rejectionReason;

  @Column(name = "crop_width")
  private Integer cropWidth;

  @Column(name = "crop_height")
  private Integer cropHeight;

  @Column(name = "crop_center_x")
  private Integer cropCenterX;

  @Column(name = "crop_center_y")
  private Integer cropCenterY;

  @Column(name = "crop_radius")
  private Integer cropRadius;
}
