package com.discordia.server.adapter.out.persistence.icon;

import com.discordia.server.domain.model.ServerIconStatus;
import com.discordia.server.domain.model.ServerIconThumbnailState;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "server_icon_uploads")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ServerIconUploadEntity {

  @Id
  @Column(name = "upload_id")
  private UUID uploadId;

  @Column(name = "server_id", nullable = false)
  private UUID serverId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 10)
  private ServerIconStatus status;

  @Column(nullable = false)
  private boolean selected;

  @Column(name = "content_type", nullable = false, length = 20)
  private String contentType;

  @Column(name = "size_bytes", nullable = false)
  private long sizeBytes;

  @Column(name = "crop_width", nullable = false)
  private int cropWidth;

  @Column(name = "crop_height", nullable = false)
  private int cropHeight;

  @Column(name = "crop_center_x", nullable = false)
  private int cropCenterX;

  @Column(name = "crop_center_y", nullable = false)
  private int cropCenterY;

  @Column(name = "crop_radius", nullable = false)
  private int cropRadius;

  @Column(name = "image_object", length = 200)
  private String imageObject;

  @Enumerated(EnumType.STRING)
  @Column(name = "thumbnail_state", nullable = false, length = 10)
  private ServerIconThumbnailState thumbnailState;

  @Column(name = "thumbnail_object", length = 200)
  private String thumbnailObject;

  @Column(name = "rejection_reason", length = 200)
  private String rejectionReason;

  @Column(name = "upload_expires_at", nullable = false)
  private Instant uploadExpiresAt;

  @Column(name = "created_by", nullable = false, length = 22)
  private String createdBy;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;
}
