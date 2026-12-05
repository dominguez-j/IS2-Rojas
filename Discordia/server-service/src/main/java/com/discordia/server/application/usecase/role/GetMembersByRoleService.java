package com.discordia.server.application.usecase.role;

import com.discordia.server.application.command.role.GetMembersByRoleCommand;
import com.discordia.server.application.port.in.role.GetMembersByRoleUseCase;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.role.RoleNotFoundException;
import com.discordia.server.domain.exception.role.RoleServerMismatchException;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Role;
import com.discordia.server.domain.model.ServerMember;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class GetMembersByRoleService implements GetMembersByRoleUseCase {

  private final RoleRepositoryPort roleRepositoryPort;
  private final MemberRoleRepositoryPort memberRoleRepositoryPort;
  private final ServerMemberRepositoryPort serverMemberRepositoryPort;
  private final ServerPermissionVerifier permissionVerifier;

  public GetMembersByRoleService(
      RoleRepositoryPort roleRepositoryPort,
      MemberRoleRepositoryPort memberRoleRepositoryPort,
      ServerMemberRepositoryPort serverMemberRepositoryPort,
      ServerPermissionVerifier permissionVerifier) {
    this.roleRepositoryPort = roleRepositoryPort;
    this.memberRoleRepositoryPort = memberRoleRepositoryPort;
    this.serverMemberRepositoryPort = serverMemberRepositoryPort;
    this.permissionVerifier = permissionVerifier;
  }

  @Override
  public List<ServerMember> execute(GetMembersByRoleCommand command, String requesterUsername) {
    permissionVerifier.require(command.serverId(), requesterUsername, Permission.MANAGE_ROLES);

    Role role =
        roleRepositoryPort
            .findById(command.roleId())
            .filter(existing -> existing.deletedAt() == null)
            .orElseThrow(
                () -> new RoleNotFoundException("Role not found with id " + command.roleId()));

    if (!role.serverId().equals(command.serverId())) {
      throw new RoleServerMismatchException("Role " + role.roleId() + " belongs to another server");
    }

    List<MemberRole> assignments =
        memberRoleRepositoryPort.findByServerIdAndRoleId(command.serverId(), command.roleId());
    if (assignments.isEmpty()) {
      return List.of();
    }

    Set<String> memberUsernames =
        assignments.stream().map(MemberRole::memberUsername).collect(Collectors.toSet());

    return serverMemberRepositoryPort.findByServerId(command.serverId()).stream()
        .filter(m -> memberUsernames.contains(m.username()))
        .toList();
  }
}
