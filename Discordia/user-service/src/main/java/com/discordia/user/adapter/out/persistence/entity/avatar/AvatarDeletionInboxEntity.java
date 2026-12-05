package com.discordia.user.adapter.out.persistence.entity.avatar;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "avatar_deletion_inbox")
@Getter
@Setter
@NoArgsConstructor
public class AvatarDeletionInboxEntity {
  @Id private UUID eventId;

  @Column(nullable = false)
  private UUID deletionId;

  @Column(nullable = false)
  private Instant processedAt;
}
