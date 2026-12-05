package com.discordia.server.application.port.out;

import com.discordia.server.domain.model.RolePermission;
import java.util.Collection;
import java.util.List;

public interface RolePermissionRepositoryPort {

  RolePermission save(RolePermission permission);

  /** Otorgamientos vigentes de los roles indicados; las otorgaciones dadas de baja se ignoran. */
  List<RolePermission> findByRoleIdIn(Collection<Long> roleIds);

  /**
   * Incluye las otorgaciones dadas de baja de un rol, que aún ocupan (role_id, permission_code),
   * para poder reactivarlas en lugar de insertar filas que violarían la clave primaria.
   */
  List<RolePermission> findAnyByRoleId(Long roleId);
}
