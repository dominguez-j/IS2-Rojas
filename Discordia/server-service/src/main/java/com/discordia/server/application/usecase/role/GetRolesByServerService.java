package com.discordia.server.application.usecase.role;

import com.discordia.server.application.command.role.GetRolesByServerCommand;
import com.discordia.server.application.port.in.role.GetRolesByServerUseCase;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.role.RoleWithPermissions;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Role;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

@Service
public class GetRolesByServerService implements GetRolesByServerUseCase {

  private final RoleRepositoryPort roleRepositoryPort;
  private final RolePermissionRepositoryPort rolePermissionRepositoryPort;
  private final ServerRepositoryPort serverRepositoryPort;

  public GetRolesByServerService(
      RoleRepositoryPort roleRepositoryPort,
      RolePermissionRepositoryPort rolePermissionRepositoryPort,
      ServerRepositoryPort serverRepositoryPort) {
    this.roleRepositoryPort = roleRepositoryPort;
    this.rolePermissionRepositoryPort = rolePermissionRepositoryPort;
    this.serverRepositoryPort = serverRepositoryPort;
  }

  @Override
  public List<RoleWithPermissions> execute(GetRolesByServerCommand command) {
    serverRepositoryPort
        .findById(command.serverId())
        .orElseThrow(
            () -> new ServerNotFoundException("Server not found with id " + command.serverId()));

    List<Role> roles = roleRepositoryPort.findByServerId(command.serverId());
    if (roles.isEmpty()) {
      return List.of();
    }

    // Una sola consulta de permisos para todos los roles del servidor, no una por rol.
    Map<Long, Set<Permission>> permissionsByRole = new HashMap<>();
    rolePermissionRepositoryPort
        .findByRoleIdIn(roles.stream().map(Role::roleId).toList())
        .forEach(
            row ->
                permissionsByRole
                    .computeIfAbsent(row.roleId(), id -> EnumSet.noneOf(Permission.class))
                    .add(row.permission()));

    List<RoleWithPermissions> result = new ArrayList<>();
    for (Role role : roles) {
      result.add(
          new RoleWithPermissions(role, permissionsByRole.getOrDefault(role.roleId(), Set.of())));
    }
    return result;
  }
}
