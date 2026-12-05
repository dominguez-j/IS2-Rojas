package com.discordia.user.adapter.out.persistence.entity.twofactor;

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
@Table(name = "two_factor_recovery_codes")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class RecoveryCodeEntity {
  @Id
  @Column(name = "code_id")
  private UUID codeId;

  @Column(nullable = false, length = 22)
  private String username;

  @Column(name = "code_hash", nullable = false, length = 72)
  private String codeHash;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "used_at")
  private Instant usedAt;
}
