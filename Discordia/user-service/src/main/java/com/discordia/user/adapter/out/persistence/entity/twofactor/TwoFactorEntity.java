package com.discordia.user.adapter.out.persistence.entity.twofactor;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "two_factor_settings")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class TwoFactorEntity {
  @Id
  @Column(length = 22)
  private String username;

  @Column(name = "secret_ciphertext", nullable = false, length = 255)
  private String secretCiphertext;

  @Column(nullable = false)
  private boolean enabled;

  @Column(name = "last_used_step")
  private Long lastUsedStep;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "enabled_at")
  private Instant enabledAt;

  @Column(name = "updated_at")
  private Instant updatedAt;
}
