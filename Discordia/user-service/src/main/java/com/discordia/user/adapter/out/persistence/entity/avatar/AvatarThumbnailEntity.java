package com.discordia.user.adapter.out.persistence.entity.avatar;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "avatar_thumbnails")
@Getter
@Setter
@NoArgsConstructor
public class AvatarThumbnailEntity {
  @Id
  @Column(name = "upload_id")
  private UUID uploadId;

  @Column(nullable = false, length = 16)
  private String status;

  @Column(name = "thumbnail_bucket", length = 222)
  private String thumbnailBucket;

  @Column(name = "thumbnail_object", length = 1024)
  private String thumbnailObject;

  @Column(name = "thumbnail_generation")
  private Long thumbnailGeneration;

  @Column(name = "content_type", length = 32)
  private String contentType;

  @Column(name = "size_bytes")
  private Long sizeBytes;

  private Integer width;

  private Integer height;

  @Column(name = "failure_reason", length = 64)
  private String failureReason;

  @Column(name = "completed_at", nullable = false)
  private Instant completedAt;

  @Column(name = "invalidated_at")
  private Instant invalidatedAt;
}
