package com.discordia.server.adapter.out.persistence.role;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "roles")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RoleEntity {

  @Column(name = "role_id")
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long roleId;

  @Column(name = "server_id", nullable = false)
  private UUID serverId;

  @Column(nullable = false, length = 30)
  private String name;

  @Column(nullable = false, length = 7)
  private String color;

  @Column(nullable = false)
  private int position;

  @Column(name = "created_by", nullable = false, length = 22)
  private String createdBy;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_by", length = 22)
  private String updatedBy;

  @Column(name = "updated_at")
  private Instant updatedAt;

  @Column(name = "deleted_by", length = 22)
  private String deletedBy;

  @Column(name = "deleted_at")
  private Instant deletedAt;

  @jakarta.persistence.PrePersist
  protected void onCreate() {
    this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
  }
}
