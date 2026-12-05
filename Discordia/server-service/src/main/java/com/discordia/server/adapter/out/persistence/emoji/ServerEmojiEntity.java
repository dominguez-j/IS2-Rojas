package com.discordia.server.adapter.out.persistence.emoji;

import com.discordia.server.domain.model.EmojiStatus;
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
@Table(name = "server_emojis")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ServerEmojiEntity {

  @Id
  @Column(name = "emoji_id")
  private UUID emojiId;

  @Column(name = "server_id", nullable = false)
  private UUID serverId;

  @Column(nullable = false, length = 32)
  private String name;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 10)
  private EmojiStatus status;

  @Column(name = "content_type", nullable = false, length = 20)
  private String contentType;

  @Column(name = "size_bytes", nullable = false)
  private long sizeBytes;

  @Column(name = "image_object", length = 200)
  private String imageObject;

  @Column(name = "rejection_reason", length = 200)
  private String rejectionReason;

  @Column(name = "upload_expires_at", nullable = false)
  private Instant uploadExpiresAt;

  @Column(name = "created_by", nullable = false, length = 22)
  private String createdBy;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "deleted_by", length = 22)
  private String deletedBy;

  @Column(name = "deleted_at")
  private Instant deletedAt;
}
