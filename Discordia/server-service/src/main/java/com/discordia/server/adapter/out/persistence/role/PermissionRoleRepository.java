package com.discordia.server.adapter.out.persistence.role;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface PermissionRoleRepository
    extends JpaRepository<PermissionRoleEntity, PermissionRoleId> {

  List<PermissionRoleEntity> findByIdRoleIdInAndDeletedAtIsNull(Collection<Long> roleIds);

  /**
   * Incluye las otorgaciones dadas de baja: la clave primaria sigue ocupada por ellas y el caso de
   * uso necesita revivir la fila en lugar de insertar una que violaría la PK.
   */
  List<PermissionRoleEntity> findByIdRoleId(Long roleId);
}
