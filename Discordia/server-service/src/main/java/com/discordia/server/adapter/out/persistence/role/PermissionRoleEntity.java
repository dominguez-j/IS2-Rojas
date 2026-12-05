package com.discordia.server.adapter.out.persistence.role;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "permissions_roles")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PermissionRoleEntity {

  @EmbeddedId private PermissionRoleId id;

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
}
