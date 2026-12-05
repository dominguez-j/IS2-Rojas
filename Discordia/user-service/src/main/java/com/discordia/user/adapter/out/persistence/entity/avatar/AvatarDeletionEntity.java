package com.discordia.user.adapter.out.persistence.entity.avatar;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "avatar_deletions")
@Getter
@Setter
@NoArgsConstructor
public class AvatarDeletionEntity {
  @Id private UUID deletionId;
  @Version private Long version;

  @Column(nullable = false)
  private UUID uploadId;

  @Column(nullable = false, columnDefinition = "TEXT")
  private String objects;

  @Column(nullable = false, length = 200)
  private String reason;

  @Column(nullable = false)
  private Instant notBefore;

  @Column(nullable = false)
  private long requestNumber;

  @Column(nullable = false)
  private UUID eventId;

  @Column(nullable = false)
  private Instant retryAfter;

  private Instant completedAt;

  /**
   * Obligación histórica retirada por una política sustituida; no equivale a borrado completado.
   */
  private Instant withdrawnAt;
}
