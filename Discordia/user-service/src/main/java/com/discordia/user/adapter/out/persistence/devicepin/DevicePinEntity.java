package com.discordia.user.adapter.out.persistence.devicepin;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(
    name = "device_pins",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uq_device_pin_user_device",
            columnNames = {"username", "device_id"}))
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class DevicePinEntity {
  @Id
  @Column(name = "pin_id")
  private UUID pinId;

  @Column(nullable = false, length = 22)
  private String username;

  @Column(name = "device_id", nullable = false, length = 64)
  private String deviceId;

  @Column(name = "pin_hash", nullable = false, length = 72)
  private String pinHash;

  @Column(name = "device_secret_hash", nullable = false, unique = true, length = 64)
  private String deviceSecretHash;

  @Column(name = "failed_attempts", nullable = false)
  private int failedAttempts;

  @Column(name = "locked_until")
  private Instant lockedUntil;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at")
  private Instant updatedAt;
}
