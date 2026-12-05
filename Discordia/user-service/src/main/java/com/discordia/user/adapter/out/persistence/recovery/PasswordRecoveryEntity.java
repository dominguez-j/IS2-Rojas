package com.discordia.user.adapter.out.persistence.recovery;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "password_recovery_requests")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class PasswordRecoveryEntity {
  @Id
  @Column(name = "recovery_id")
  private UUID recoveryId;

  @Column(nullable = false, length = 22)
  private String username;

  @Column(name = "token_hash", nullable = false, unique = true, length = 64)
  private String tokenHash;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "expires_at", nullable = false)
  private Instant expiresAt;

  @Column(name = "used_at")
  private Instant usedAt;
}
