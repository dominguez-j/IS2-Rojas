package com.discordia.server.adapter.out.persistence.server;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Generated;

@Entity
@Table(name = "servers")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ServerEntity {

  @Id
  @Generated
  @Column(name = "server_id")
  private UUID serverId;

  @Column(name = "name", nullable = false, length = 100)
  private String name;

  @Column(name = "description", length = 1024)
  private String description;

  @Column(name = "owner_username", nullable = false, length = 22)
  private String ownerUsername;

  @Column(name = "default_role_id")
  private Long defaultRoleId;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "created_by", nullable = false, length = 22)
  private String createdBy;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  @Column(name = "updated_by", nullable = false, length = 22)
  private String updatedBy;

  @Column(name = "deleted_at")
  private Instant deletedAt;

  @Column(name = "deleted_by", length = 22)
  private String deletedBy;
}
