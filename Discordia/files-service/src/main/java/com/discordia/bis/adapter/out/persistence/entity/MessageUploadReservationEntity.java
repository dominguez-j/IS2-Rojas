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
@Table(name = "message_upload_reservation")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MessageUploadReservationEntity {
  @Id
  @Column(name = "upload_id")
  private UUID uploadId;

  @Column(name = "actor_id", nullable = false, columnDefinition = "text")
  private String actorId;

  @Column(name = "idempotency_key", nullable = false)
  private UUID idempotencyKey;

  @Column(name = "server_id")
  private UUID serverId;

  @Column(name = "scope_id", nullable = false)
  private UUID scopeId;

  @Column(nullable = false, columnDefinition = "text")
  private String filename;

  @Column(name = "object_key", nullable = false, columnDefinition = "text")
  private String objectKey;

  @Column(name = "expires_at", nullable = false)
  private Instant expiresAt;

  @Column(nullable = false)
  private boolean closed;

  @Column(name = "confirmed_bucket", columnDefinition = "text")
  private String confirmedBucket;

  @Column(name = "confirmed_generation")
  private Long confirmedGeneration;

  @Column(name = "confirmed_size_bytes")
  private Long confirmedSizeBytes;

  @Column(name = "object_created_at")
  private Instant objectCreatedAt;

  public void close() {
    closed = true;
  }

  public void recordFinalization(
      String bucket, long generation, long sizeBytes, Instant createdAt) {
    confirmedBucket = bucket;
    confirmedGeneration = generation;
    confirmedSizeBytes = sizeBytes;
    objectCreatedAt = createdAt;
  }
}
