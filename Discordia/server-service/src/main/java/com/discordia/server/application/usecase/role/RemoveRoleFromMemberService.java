package com.discordia.server.application.usecase.role;

import com.discordia.server.application.command.role.RemoveRoleFromMemberCommand;
import com.discordia.server.application.event.AuthorizationChangeReason;
import com.discordia.server.application.port.in.role.RemoveRoleFromMemberUseCase;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.service.AuthorizationChangeNotifier;
import com.discordia.server.application.usecase.authorization.MemberHierarchyChecker;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.role.EveryoneRoleProtectedException;
import com.discordia.server.domain.exception.role.MemberRoleNotAssignedException;
import com.discordia.server.domain.exception.role.RoleNotFoundException;
import com.discordia.server.domain.exception.role.RoleServerMismatchException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Role;
import com.discordia.server.domain.model.RolePermission;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.Username;
import java.time.Clock;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class RemoveRoleFromMemberService implements RemoveRoleFromMemberUseCase {

  private final RoleRepositoryPort roleRepositoryPort;
  private final MemberRoleRepositoryPort memberRoleRepositoryPort;
  private final ServerPermissionVerifier permissionVerifier;
  private final MemberHierarchyChecker hierarchyChecker;
  private final ServerRepositoryPort serverRepositoryPort;
  private final RolePermissionRepositoryPort rolePermissionRepositoryPort;
  private final ModerationAuditLoggerPort audit;
  private final AuthorizationChangeNotifier notifier;
  private final Clock clock;

  public RemoveRoleFromMemberService(
      RoleRepositoryPort roleRepositoryPort,
      MemberRoleRepositoryPort memberRoleRepositoryPort,
      ServerPermissionVerifier permissionVerifier,
      MemberHierarchyChecker hierarchyChecker,
      ServerRepositoryPort serverRepositoryPort,
      RolePermissionRepositoryPort rolePermissionRepositoryPort,
      ModerationAuditLoggerPort audit,
      AuthorizationChangeNotifier notifier,
      Clock clock) {
    this.roleRepositoryPort = roleRepositoryPort;
    this.memberRoleRepositoryPort = memberRoleRepositoryPort;
    this.permissionVerifier = permissionVerifier;
    this.hierarchyChecker = hierarchyChecker;
    this.serverRepositoryPort = serverRepositoryPort;
    this.rolePermissionRepositoryPort = rolePermissionRepositoryPort;
    this.audit = audit;
    this.notifier = notifier;
    this.clock = clock;
  }

  @Override
  public MemberRole execute(RemoveRoleFromMemberCommand command, String requesterUsername) {
    Server server =
        serverRepositoryPort
            .findById(command.serverId())
            .orElseThrow(
                () ->
                    new ServerNotFoundException("Server not found with id " + command.serverId()));
    String actorUsername =
        permissionVerifier.require(server, requesterUsername, Permission.MANAGE_ROLES);
    String memberUsername = new Username(command.memberUsername()).value();

    Role role =
        roleRepositoryPort
            .findById(command.roleId())
            .orElseThrow(
                () -> new RoleNotFoundException("Role not found with id " + command.roleId()));

    if (!role.serverId().equals(command.serverId())) {
      throw new RoleServerMismatchException("Role " + role.roleId() + " belongs to another server");
    }

    // @everyone es el rol que hereda todo el mundo al entrar: sacarlo de un miembro lo dejaría
    // sin los permisos base del servidor sin que exista forma de volver a dárselo desde la UI.
    if (role.isEveryoneRole()) {
      throw new EveryoneRoleProtectedException("Cannot remove the @everyone role from a member");
    }

    ensureCanManage(server, actorUsername, role);

    MemberRole assignment =
        memberRoleRepositoryPort
            .findByServerIdAndUsernameAndRoleId(command.serverId(), memberUsername, role.roleId())
            .filter(existing -> existing.deletedAt() == null)
            .orElseThrow(
                () ->
                    new MemberRoleNotAssignedException(
                        "Role " + role.roleId() + " is not assigned to " + memberUsername));

    MemberRole result = memberRoleRepositoryPort.save(assignment.markDeleted(actorUsername));
    audit.log(
        ModerationAuditEntry.forMemberRole(
            command.serverId(),
            actorUsername,
            ModerationAction.ROLE_REVOKED,
            role.name(),
            memberUsername,
            clock.instant()));
    notifier.userChanged(
        command.serverId(), memberUsername, AuthorizationChangeReason.ROLE_REMOVED);
    return result;
  }

  /**
   * {@code manage_roles} no alcanza para cualquier rol. Un rol con {@code administrator} solo lo
   * pueden dar o sacar el propietario o quien ya es administrador, igual que al editar los permisos
   * del rol: si no, alguien con {@code manage_roles} se daba control total del servidor. Además el
   * rol tiene que estar por debajo del rol más alto del actor.
   */
  private void ensureCanManage(Server server, String actorUsername, Role role) {
    boolean grantsAdministrator =
        rolePermissionRepositoryPort.findByRoleIdIn(List.of(role.roleId())).stream()
            .map(RolePermission::permission)
            .anyMatch(permission -> permission == Permission.ADMINISTRATOR);
    if (grantsAdministrator) {
      permissionVerifier.requireGrantingAdministrator(server.serverId(), actorUsername);
    }
    hierarchyChecker.ensureCanManageMemberRole(server, actorUsername, role);
  }
}
