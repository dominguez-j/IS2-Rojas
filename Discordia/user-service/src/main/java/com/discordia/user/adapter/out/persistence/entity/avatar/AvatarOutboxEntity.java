package com.discordia.user.adapter.out.persistence.entity.avatar;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.*;

/** Fila de mensaje de avatar; el payload se conserva sin cambios entre publicaciones. */
@Entity(name = "AvatarOutboxEntity")
@Table(name = "avatar_outbox")
@Getter
@Setter
@NoArgsConstructor
public class AvatarOutboxEntity {
  @Id private UUID eventId;

  @Column(nullable = false)
  private UUID deletionId;

  @Column(nullable = false)
  private String eventType;

  @Column(nullable = false)
  private String exchangeName;

  @Column(nullable = false)
  private String routingKey;

  @Column(nullable = false, columnDefinition = "TEXT")
  private String payload;

  @Column(nullable = false)
  private Instant createdAt;

  private Instant publishedAt;

  @Column(nullable = false)
  private Instant nextAttemptAt;

  @Column(nullable = false)
  private int attempts;

  private UUID leaseToken;
  private Instant leaseUntil;
}
