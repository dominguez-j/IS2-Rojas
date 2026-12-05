package com.discordia.server.adapter.out.persistence.channel;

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
public class ChannelRolePermissionId implements Serializable {

  @Column(name = "channel_id", nullable = false)
  private UUID channelId;

  @Column(name = "role_id", nullable = false)
  private Long roleId;

  @Column(name = "permission_code", nullable = false, length = 40)
  private String permissionCode;
}
