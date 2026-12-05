package com.discordia.server.application.service;

import com.discordia.server.application.command.role.AssignRoleToMemberCommand;
import com.discordia.server.application.command.role.CreateRoleCommand;
import com.discordia.server.application.command.role.DeleteRoleCommand;
import com.discordia.server.application.command.role.GetRolesByServerCommand;
import com.discordia.server.application.command.role.RemoveRoleFromMemberCommand;
import com.discordia.server.application.command.role.UpdateRoleCommand;
import com.discordia.server.application.port.in.role.AssignRoleToMemberUseCase;
import com.discordia.server.application.port.in.role.CreateRoleUseCase;
import com.discordia.server.application.port.in.role.DeleteRoleUseCase;
import com.discordia.server.application.port.in.role.GetRolesByServerUseCase;
import com.discordia.server.application.port.in.role.RemoveRoleFromMemberUseCase;
import com.discordia.server.application.port.in.role.UpdateRoleUseCase;
import com.discordia.server.application.result.role.RoleWithPermissions;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Role;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Frontera transaccional de los casos de uso de roles. Asignar y quitar roles, y borrar un rol con
 * sus asignaciones y permisos, se resuelven en una sola transacción.
 */
@Service
public class RoleApplicationService {

  private final CreateRoleUseCase createRoleUseCase;
  private final UpdateRoleUseCase updateRoleUseCase;
  private final DeleteRoleUseCase deleteRoleUseCase;
  private final GetRolesByServerUseCase getRolesByServerUseCase;
  private final AssignRoleToMemberUseCase assignRoleToMemberUseCase;
  private final RemoveRoleFromMemberUseCase removeRoleFromMemberUseCase;

  public RoleApplicationService(
      CreateRoleUseCase createRoleUseCase,
      UpdateRoleUseCase updateRoleUseCase,
      DeleteRoleUseCase deleteRoleUseCase,
      GetRolesByServerUseCase getRolesByServerUseCase,
      AssignRoleToMemberUseCase assignRoleToMemberUseCase,
      RemoveRoleFromMemberUseCase removeRoleFromMemberUseCase) {
    this.createRoleUseCase = createRoleUseCase;
    this.updateRoleUseCase = updateRoleUseCase;
    this.deleteRoleUseCase = deleteRoleUseCase;
    this.getRolesByServerUseCase = getRolesByServerUseCase;
    this.assignRoleToMemberUseCase = assignRoleToMemberUseCase;
    this.removeRoleFromMemberUseCase = removeRoleFromMemberUseCase;
  }

  @Transactional
  public RoleWithPermissions createRole(
      UUID serverId,
      String name,
      String color,
      Set<Permission> permissions,
      String requesterUsername) {
    return createRoleUseCase.execute(
        new CreateRoleCommand(serverId, name, color, permissions), requesterUsername);
  }

  @Transactional
  public RoleWithPermissions updateRole(
      Long roleId,
      String name,
      String color,
      Integer position,
      Set<Permission> permissions,
      String requesterUsername) {
    return updateRoleUseCase.execute(
        new UpdateRoleCommand(roleId, name, color, position, permissions), requesterUsername);
  }

  @Transactional
  public Role deleteRole(Long roleId, String requesterUsername) {
    return deleteRoleUseCase.execute(new DeleteRoleCommand(roleId), requesterUsername);
  }

  @Transactional(readOnly = true)
  public List<RoleWithPermissions> getRolesByServer(UUID serverId) {
    return getRolesByServerUseCase.execute(new GetRolesByServerCommand(serverId));
  }

  @Transactional
  public MemberRole assignRoleToMember(
      UUID serverId, String memberUsername, Long roleId, String requesterUsername) {
    return assignRoleToMemberUseCase.execute(
        new AssignRoleToMemberCommand(serverId, memberUsername, roleId), requesterUsername);
  }

  @Transactional
  public MemberRole removeRoleFromMember(
      UUID serverId, String memberUsername, Long roleId, String requesterUsername) {
    return removeRoleFromMemberUseCase.execute(
        new RemoveRoleFromMemberCommand(serverId, memberUsername, roleId), requesterUsername);
  }
}
