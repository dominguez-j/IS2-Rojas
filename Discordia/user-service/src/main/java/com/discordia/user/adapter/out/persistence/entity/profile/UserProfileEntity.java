package com.discordia.user.adapter.out.persistence.entity.profile;

import com.discordia.user.domain.model.valueObject.UserProfileState;
import com.discordia.user.domain.model.valueObject.UserProfileStateSource;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "user_profiles")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserProfileEntity {
  @Id
  @Column(name = "profile_id", nullable = false)
  private UUID profileId;

  @Column(nullable = false, unique = true, length = 22)
  private String username;

  @Column(nullable = false, length = 22)
  private String alias;

  @Column(nullable = false, length = 2000)
  private String description;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 32)
  private UserProfileState state;

  @Enumerated(EnumType.STRING)
  @Column(name = "state_source", nullable = false, length = 16)
  private UserProfileStateSource stateSource;

  @Column(name = "status_text", length = 64)
  private String statusText;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at")
  private Instant updatedAt;

  @Column(name = "deleted_at")
  private Instant deletedAt;
}
