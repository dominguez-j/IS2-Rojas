package com.discordia.server.adapter.out.persistence.role;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Embeddable
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PermissionRoleId implements Serializable {

  @Column(name = "role_id", nullable = false)
  private Long roleId;

  @Column(name = "permission_code", nullable = false, length = 40)
  private String permissionCode;
}
