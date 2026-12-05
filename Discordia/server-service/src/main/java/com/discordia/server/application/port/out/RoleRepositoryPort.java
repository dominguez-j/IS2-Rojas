package com.discordia.server.application.port.out;

import com.discordia.server.domain.model.Role;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RoleRepositoryPort {
  Role save(Role role);

  Optional<Role> findById(Long roleId);

  List<Role> findByServerId(UUID serverId);

  boolean existsByServerIdAndNameIgnoreCase(UUID serverId, String name);

  int findMaxPositionByServerId(UUID serverId);

  /** Da de baja lógica todas las asignaciones de un rol que sigue vigente. */
  void softDeleteAssignmentsByRoleId(Long roleId, String updatedBy);
}
