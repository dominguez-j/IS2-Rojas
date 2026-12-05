package com.discordia.user.adapter.out.persistence.entity.avatar;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "avatar_settings")
@Getter
@Setter
@NoArgsConstructor
public class AvatarSettingsEntity {
  @Id
  @Column(length = 22)
  private String username;

  @Column(name = "fallback_color", length = 7)
  private String fallbackColor;

  @Column(name = "removed_through_sequence", nullable = false)
  private long removedThroughSequence;
}
