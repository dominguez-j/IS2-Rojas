package com.discordia.server.application.usecase.role;

import com.discordia.server.application.command.role.CreateRoleCommand;
import com.discordia.server.application.port.in.role.CreateRoleUseCase;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.role.RoleWithPermissions;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.role.RoleAlreadyExistsException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Role;
import com.discordia.server.domain.model.RolePermission;
import com.discordia.server.domain.model.Server;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;

@Service
public class CreateRoleService implements CreateRoleUseCase {

  private final RoleRepositoryPort roleRepositoryPort;
  private final RolePermissionRepositoryPort rolePermissionRepositoryPort;
  private final ServerPermissionVerifier permissionVerifier;
  private final ServerRepositoryPort serverRepositoryPort;
  private final ModerationAuditLoggerPort audit;
  private final Clock clock;

  public CreateRoleService(
      RoleRepositoryPort roleRepositoryPort,
      RolePermissionRepositoryPort rolePermissionRepositoryPort,
      ServerPermissionVerifier permissionVerifier,
      ServerRepositoryPort serverRepositoryPort,
      ModerationAuditLoggerPort audit,
      Clock clock) {
    this.roleRepositoryPort = roleRepositoryPort;
    this.rolePermissionRepositoryPort = rolePermissionRepositoryPort;
    this.permissionVerifier = permissionVerifier;
    this.serverRepositoryPort = serverRepositoryPort;
    this.audit = audit;
    this.clock = clock;
  }

  @Override
  public RoleWithPermissions execute(CreateRoleCommand command, String requesterUsername) {
    Server server =
        serverRepositoryPort
            .findById(command.serverId())
            .orElseThrow(
                () ->
                    new ServerNotFoundException("Server not found with id " + command.serverId()));

    String actorUsername =
        permissionVerifier.require(server, requesterUsername, Permission.MANAGE_ROLES);

    // Otorgar administrator entregaría el control total del servidor, así que lo reserva a
    // propietario y administradores aunque quien cree el rol tenga manage_roles.
    if (command.permissions().contains(Permission.ADMINISTRATOR)) {
      permissionVerifier.requireGrantingAdministrator(command.serverId(), actorUsername);
    }

    if (roleRepositoryPort.existsByServerIdAndNameIgnoreCase(command.serverId(), command.name())) {
      throw new RoleAlreadyExistsException(
          "A role with name '" + command.name() + "' already exists in this server.");
    }

    // Los roles nuevos nacen abajo, justo sobre @everyone, para que los roles del actor sigan
    // quedándole por encima y pueda administrarlos.
    Role created = placeAtBottom(command, actorUsername);

    // Un rol nuevo arranca con el set por defecto (ver y escribir canales) si el request no
    // indica permisos; así todas las pantallas muestran esas dos tildadas por defecto.
    Set<Permission> permissions =
        command.permissions().isEmpty() ? Role.DEFAULT_ROLE_PERMISSIONS : command.permissions();

    // Delegar: cada permiso concedido tiene que estar en la unión de los del actor.
    permissionVerifier.requireGrantablePermissions(server, actorUsername, permissions);

    for (var permission : permissions) {
      rolePermissionRepositoryPort.save(
          RolePermission.grant(created.roleId(), permission, actorUsername));
    }

    audit.log(
        ModerationAuditEntry.forRole(
            server.serverId(),
            actorUsername,
            ModerationAction.ROLE_CREATED,
            created.name(),
            clock.instant()));

    return new RoleWithPermissions(created, permissions);
  }

  /**
   * Inserta el rol nuevo en la base de la jerarquía y renumera el resto para que las posiciones
   * queden contiguas, que es lo que asume el reordenamiento.
   */
  private Role placeAtBottom(CreateRoleCommand command, String actorUsername) {
    List<Role> ordered = new ArrayList<>(roleRepositoryPort.findByServerId(command.serverId()));

    // @everyone ocupa la posición 0 y nunca se mueve; el rol nuevo entra justo debajo.
    int insertAt = ordered.isEmpty() ? 0 : 1;
    Role created =
        Role.create(command.serverId(), command.name(), command.color(), insertAt, actorUsername);
    Role saved = roleRepositoryPort.save(created);

    ordered.add(Math.min(insertAt, ordered.size()), saved);
    Role result = saved;
    for (int i = 0; i < ordered.size(); i++) {
      Role persisted = roleRepositoryPort.save(ordered.get(i).withPosition(i, actorUsername));
      // El id todavía puede venir nulo en la primera escritura, así que se compara por valor.
      if (Objects.equals(persisted.roleId(), saved.roleId())) {
        result = persisted;
      }
    }
    return result;
  }
}
