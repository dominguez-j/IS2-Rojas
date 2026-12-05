package com.discordia.user.adapter.out.persistence.entity.avatar;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "avatar_validation_inbox")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class AvatarValidationInboxEntity {
  @Id
  @Column(name = "event_id")
  private UUID eventId;

  @Column(name = "upload_id", nullable = false)
  private UUID uploadId;

  @Column(name = "processed_at", nullable = false)
  private Instant processedAt;
}
