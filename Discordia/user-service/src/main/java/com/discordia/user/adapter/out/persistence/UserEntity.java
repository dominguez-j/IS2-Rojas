package com.discordia.user.adapter.out.persistence;

import com.discordia.user.domain.model.AccountStatus;
import com.discordia.user.domain.model.PlatformRole;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import lombok.*;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserEntity {

  @Id
  @Column(nullable = false, length = 22)
  private String username;

  @Column(unique = true, length = 40, nullable = false)
  private String email;

  @Column(columnDefinition = "TEXT")
  private String password;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, name = "account_status", length = 16)
  @Builder.Default
  private AccountStatus accountStatus = AccountStatus.ACTIVE;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, name = "platform_role", length = 16)
  @Builder.Default
  private PlatformRole platformRole = PlatformRole.USER;

  @Column(nullable = false, name = "created_at")
  private Instant createdAt;

  @Column(name = "updated_at")
  private Instant updatedAt;

  @Column(name = "updated_by")
  private String updatedBy;

  @Column(name = "deleted_at")
  private Instant deletedAt;

  @Column(name = "deleted_by")
  private String deletedBy;

  @PrePersist
  protected void onCreate() {
    if (this.accountStatus == null) {
      this.accountStatus = AccountStatus.ACTIVE;
    }
    if (this.platformRole == null) {
      this.platformRole = PlatformRole.USER;
    }
    this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
  }
}
