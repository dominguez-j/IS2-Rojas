package com.discordia.server.adapter.out.persistence.role;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Embeddable
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MemberRoleId implements Serializable {

  @Column(name = "server_id", nullable = false)
  private UUID serverId;

  @Column(name = "member_username", nullable = false, length = 22)
  private String memberUsername;

  @Column(name = "role_id", nullable = false)
  private Long roleId;
}
