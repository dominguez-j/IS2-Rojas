package com.discordia.server.application.usecase.role;

import com.discordia.server.application.command.role.DeleteRoleCommand;
import com.discordia.server.application.event.AuthorizationChangeReason;
import com.discordia.server.application.port.in.role.DeleteRoleUseCase;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.service.AuthorizationChangeNotifier;
import com.discordia.server.application.usecase.authorization.MemberHierarchyChecker;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.role.DefaultRoleDeletionException;
import com.discordia.server.domain.exception.role.EveryoneRoleProtectedException;
import com.discordia.server.domain.exception.role.RoleNotFoundException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Role;
import com.discordia.server.domain.model.Server;
import java.time.Clock;
import org.springframework.stereotype.Service;

@Service
public class DeleteRoleService implements DeleteRoleUseCase {

  private final RoleRepositoryPort roleRepositoryPort;
  private final ServerRepositoryPort serverRepositoryPort;
  private final ServerPermissionVerifier permissionVerifier;
  private final MemberHierarchyChecker hierarchyChecker;
  private final ModerationAuditLoggerPort audit;
  private final AuthorizationChangeNotifier notifier;
  private final Clock clock;

  public DeleteRoleService(
      RoleRepositoryPort roleRepositoryPort,
      ServerRepositoryPort serverRepositoryPort,
      ServerPermissionVerifier permissionVerifier,
      MemberHierarchyChecker hierarchyChecker,
      ModerationAuditLoggerPort audit,
      AuthorizationChangeNotifier notifier,
      Clock clock) {
    this.roleRepositoryPort = roleRepositoryPort;
    this.serverRepositoryPort = serverRepositoryPort;
    this.permissionVerifier = permissionVerifier;
    this.hierarchyChecker = hierarchyChecker;
    this.audit = audit;
    this.notifier = notifier;
    this.clock = clock;
  }

  @Override
  public Role execute(DeleteRoleCommand command, String requesterUsername) {
    Role role =
        roleRepositoryPort
            .findById(command.roleId())
            .filter(existing -> existing.deletedAt() == null)
            .orElseThrow(
                () -> new RoleNotFoundException("Role not found with id " + command.roleId()));

    if (role.isEveryoneRole()) {
      throw new EveryoneRoleProtectedException("Cannot delete the @everyone role");
    }

    String actorUsername =
        permissionVerifier.require(role.serverId(), requesterUsername, Permission.MANAGE_ROLES);

    // Borrar el rol por defecto dejaría `servers.default_role_id` apuntando a un rol dado de
    // baja. El borrado es lógico, así que la FK no lo impide y el síntoma aparece mucho después:
    // los miembros nuevos dejan de recibir ese rol y el join lo saltea en silencio. Se resuelve
    // dejando de configurarlo como rol por defecto y borrándolo después.
    Server server =
        serverRepositoryPort
            .findById(role.serverId())
            .orElseThrow(
                () -> new ServerNotFoundException("Server not found with id " + role.serverId()));

    if (server.defaultRoleId() != null && server.defaultRoleId().equals(role.roleId())) {
      throw new DefaultRoleDeletionException(
          "Cannot delete the role configured as the server's default role; unset it as the default"
              + " role first");
    }

    // Borrar es la operación de jerarquía más fuerte: no se puede borrar un rol que esté por
    // encima del propio. El propietario queda por encima de todos y no se le restringe.
    hierarchyChecker.ensureCanReorderRole(server, actorUsername, role);

    Role deleted = roleRepositoryPort.save(role.markDeleted(actorUsername));
    roleRepositoryPort.softDeleteAssignmentsByRoleId(role.roleId(), actorUsername);
    audit.log(
        ModerationAuditEntry.forRole(
            role.serverId(),
            actorUsername,
            ModerationAction.ROLE_DELETED,
            role.name(),
            clock.instant()));
    notifier.serverChanged(role.serverId(), AuthorizationChangeReason.ROLE_DELETED);
    return deleted;
  }
}
