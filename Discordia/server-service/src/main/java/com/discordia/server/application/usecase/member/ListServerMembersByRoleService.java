package com.discordia.server.application.usecase.member;

import com.discordia.server.application.command.member.ListServerMembersByRoleCommand;
import com.discordia.server.application.port.in.member.ListServerMembersByRoleUseCase;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.domain.exception.role.RoleNotFoundException;
import com.discordia.server.domain.exception.role.RoleServerMismatchException;
import com.discordia.server.domain.model.Role;
import com.discordia.server.domain.model.ServerMember;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Filtra los miembros de un servidor por rol. La existencia del servidor ya la verifica el servicio
 * de aplicación. Aquí se valida que el rol pertenezca al servidor de la ruta y se cruza cada
 * asignación con {@code server_members}, para no exponer asignaciones de miembros que ya no
 * pertenecen al servidor.
 */
@Service
public class ListServerMembersByRoleService implements ListServerMembersByRoleUseCase {

  private final MemberRoleRepositoryPort memberRoleRepositoryPort;
  private final RoleRepositoryPort roleRepositoryPort;
  private final ServerMemberRepositoryPort serverMemberRepositoryPort;

  public ListServerMembersByRoleService(
      MemberRoleRepositoryPort memberRoleRepositoryPort,
      RoleRepositoryPort roleRepositoryPort,
      ServerMemberRepositoryPort serverMemberRepositoryPort) {
    this.memberRoleRepositoryPort = memberRoleRepositoryPort;
    this.roleRepositoryPort = roleRepositoryPort;
    this.serverMemberRepositoryPort = serverMemberRepositoryPort;
  }

  @Override
  public List<ServerMember> execute(ListServerMembersByRoleCommand command) {
    Role role =
        roleRepositoryPort
            .findById(command.roleId())
            .filter(existing -> existing.deletedAt() == null)
            .orElseThrow(
                () -> new RoleNotFoundException("Role not found with id " + command.roleId()));

    if (!role.serverId().equals(command.serverId())) {
      throw new RoleServerMismatchException("Role " + role.roleId() + " belongs to another server");
    }

    return memberRoleRepositoryPort
        .findByServerIdAndRoleId(command.serverId(), role.roleId())
        .stream()
        .map(
            assignment ->
                serverMemberRepositoryPort.findByServerIdAndUsername(
                    command.serverId(), assignment.memberUsername()))
        .flatMap(member -> member.stream())
        .toList();
  }
}
