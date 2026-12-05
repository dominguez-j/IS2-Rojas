package com.discordia.bis.adapter.out.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "avatar_upload_reservation")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AvatarUploadReservationEntity {
  @Id
  @Column(name = "upload_id")
  private UUID uploadId;

  @Column(nullable = false, columnDefinition = "text")
  private String owner;

  @Column(name = "idempotency_key", nullable = false)
  private UUID idempotencyKey;

  @Column(name = "content_type", nullable = false, length = 32)
  private String contentType;

  @Column(name = "object_key", nullable = false, columnDefinition = "text")
  private String objectKey;

  @Column(name = "expires_at", nullable = false)
  private Instant expiresAt;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;
}
