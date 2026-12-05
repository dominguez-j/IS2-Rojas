package com.discordia.server.application.usecase.role;

import com.discordia.server.application.command.role.UpdateRoleCommand;
import com.discordia.server.application.event.AuthorizationChangeReason;
import com.discordia.server.application.port.in.role.UpdateRoleUseCase;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.role.RoleWithPermissions;
import com.discordia.server.application.service.AuthorizationChangeNotifier;
import com.discordia.server.application.usecase.authorization.MemberHierarchyChecker;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.role.AdministratorSelfRevocationException;
import com.discordia.server.domain.exception.role.EveryoneRoleProtectedException;
import com.discordia.server.domain.exception.role.RoleAlreadyExistsException;
import com.discordia.server.domain.exception.role.RoleNotFoundException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Role;
import com.discordia.server.domain.model.RolePermission;
import com.discordia.server.domain.model.Server;
import java.time.Clock;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

@Service
public class UpdateRoleService implements UpdateRoleUseCase {

  private final RoleRepositoryPort roleRepositoryPort;
  private final RolePermissionRepositoryPort rolePermissionRepositoryPort;
  private final MemberRoleRepositoryPort memberRoleRepositoryPort;
  private final ServerRepositoryPort serverRepositoryPort;
  private final ServerPermissionVerifier permissionVerifier;
  private final MemberHierarchyChecker hierarchyChecker;
  private final ModerationAuditLoggerPort audit;
  private final AuthorizationChangeNotifier notifier;
  private final Clock clock;

  public UpdateRoleService(
      RoleRepositoryPort roleRepositoryPort,
      RolePermissionRepositoryPort rolePermissionRepositoryPort,
      MemberRoleRepositoryPort memberRoleRepositoryPort,
      ServerRepositoryPort serverRepositoryPort,
      ServerPermissionVerifier permissionVerifier,
      MemberHierarchyChecker hierarchyChecker,
      ModerationAuditLoggerPort audit,
      AuthorizationChangeNotifier notifier,
      Clock clock) {
    this.roleRepositoryPort = roleRepositoryPort;
    this.rolePermissionRepositoryPort = rolePermissionRepositoryPort;
    this.memberRoleRepositoryPort = memberRoleRepositoryPort;
    this.serverRepositoryPort = serverRepositoryPort;
    this.permissionVerifier = permissionVerifier;
    this.hierarchyChecker = hierarchyChecker;
    this.audit = audit;
    this.notifier = notifier;
    this.clock = clock;
  }

  @Override
  public RoleWithPermissions execute(UpdateRoleCommand command, String requesterUsername) {
    Role role =
        roleRepositoryPort
            .findById(command.roleId())
            .filter(existing -> existing.deletedAt() == null)
            .orElseThrow(
                () -> new RoleNotFoundException("Role not found with id " + command.roleId()));

    // @everyone es fijo por completo: nombre, color, posición y permisos. Antes se podían
    // modificar solo sus permisos; ahora ese set (ver y escribir canales) es inmutable
    // también por API.
    if (role.isEveryoneRole()
        && (command.name() != null
            || command.color() != null
            || command.position() != null
            || command.permissions() != null)) {
      throw new EveryoneRoleProtectedException("Cannot modify the @everyone role");
    }

    String actorUsername =
        permissionVerifier.require(role.serverId(), requesterUsername, Permission.MANAGE_ROLES);

    // Quitarse administrator del propio rol dejaría al actor sin nada con qué administrarlo.
    ensureNotSelfRevokingAdministrator(role, command.permissions(), actorUsername);

    // `administrator` es asunto del propietario y de los administradores, en las dos direcciones:
    // entregarlo da el control total del servidor y quitarlo se lo saca a alguien. Solo
    // manage_roles alcanza para el resto de los permisos.
    if (touchesAdministrator(role, command.permissions())) {
      permissionVerifier.requireGrantingAdministrator(role.serverId(), actorUsername);
    }

    // No se puede tocar un rol que esté por encima del propio, ni siquiera para renombrarlo o
    // cambiarle el color: la jerarquía limita toda la administración del rol, no solo el
    // reordenamiento. Con la posición incluida, `ensureCanReorderRole` alcanza.
    hierarchyChecker.ensureCanReorderRole(loadServer(role.serverId()), actorUsername, role);

    // Lo anterior mira dónde está el rol hoy; esto mira a dónde va. Sin este chequeo el actor
    // podía subir su propio rol por encima de otros y después moderar a quienes estaban arriba.
    if (command.position() != null) {
      hierarchyChecker.ensureCanMoveRole(
          loadServer(role.serverId()), actorUsername, role, command.position());
    }

    // Delegar: cada permiso que se concede tiene que estar en la unión de los permisos del actor.
    // Da igual de qué rol venga: la jerarquía ya limitó arriba a qué rol se puede tocar, y un
    // permiso que el actor tiene en un rol bajo sigue siendo suyo para concederlo.
    if (command.permissions() != null) {
      permissionVerifier.requireGrantablePermissions(
          loadServer(role.serverId()), actorUsername, command.permissions());
    }

    Role updated = role;
    if (command.name() != null) {
      if (!command.name().trim().equalsIgnoreCase(role.name())
          && roleRepositoryPort.existsByServerIdAndNameIgnoreCase(
              role.serverId(), command.name())) {
        throw new RoleAlreadyExistsException(
            "A role with name '" + command.name() + "' already exists in this server.");
      }
      updated = updated.rename(command.name(), actorUsername);
    }
    if (command.color() != null) {
      updated = updated.recolor(command.color(), actorUsername);
    }

    Role saved =
        command.position() == null
            ? roleRepositoryPort.save(updated)
            : reorder(updated, command.position(), actorUsername);

    Set<Permission> permissions;
    if (command.permissions() == null) {
      permissions = currentPermissions(saved.roleId());
    } else {
      permissions = applyPermissions(saved.roleId(), command.permissions(), actorUsername);
    }

    audit.log(
        ModerationAuditEntry.forRole(
            role.serverId(),
            actorUsername,
            ModerationAction.ROLE_UPDATED,
            saved.name(),
            clock.instant()));

    notifier.serverChanged(role.serverId(), AuthorizationChangeReason.ROLE_UPDATED);
    return new RoleWithPermissions(saved, permissions);
  }

  private Server loadServer(java.util.UUID serverId) {
    return serverRepositoryPort
        .findById(serverId)
        .orElseThrow(() -> new ServerNotFoundException("Server not found with id " + serverId));
  }

  /**
   * ¿El request agrega o quita {@code administrator}? Solo cuando viene el campo de permisos y el
   * resultado difiere del estado actual: un conjunto que ya lo tenía y lo conserva no lo toca.
   */
  private boolean touchesAdministrator(Role role, Set<Permission> requested) {
    if (requested == null) {
      return false;
    }
    boolean hadIt =
        rolePermissionRepositoryPort.findByRoleIdIn(List.of(role.roleId())).stream()
            .map(RolePermission::permission)
            .anyMatch(permission -> permission == Permission.ADMINISTRATOR);
    return hadIt != requested.contains(Permission.ADMINISTRATOR);
  }

  /**
   * Rechaza quitarle {@code administrator} al rol que el propio actor tiene. Sin este chequeo un
   * administrador se auto-privilegia y el servidor queda sin nadie que pueda administrarlo.
   *
   * <p>Solo aplica cuando el request cambia permisos de verdad: si no viene el campo, no se está
   * revocando nada.
   */
  private void ensureNotSelfRevokingAdministrator(
      Role role, Set<Permission> requested, String actorUsername) {
    if (requested == null || requested.contains(Permission.ADMINISTRATOR)) {
      return;
    }

    boolean roleHasAdministrator =
        rolePermissionRepositoryPort.findByRoleIdIn(List.of(role.roleId())).stream()
            .map(RolePermission::permission)
            .anyMatch(permission -> permission == Permission.ADMINISTRATOR);

    boolean actorHasRole =
        memberRoleRepositoryPort
            .findByServerIdAndMemberUsernameAndDeletedAtIsNull(role.serverId(), actorUsername)
            .stream()
            .anyMatch(assignment -> assignment.roleId().equals(role.roleId()));

    if (roleHasAdministrator && actorHasRole) {
      throw new AdministratorSelfRevocationException(
          "Cannot remove the 'administrator' permission from your own role");
    }
  }

  private Role reorder(Role target, int requestedPosition, String actorUsername) {
    List<Role> siblings = new ArrayList<>(roleRepositoryPort.findByServerId(target.serverId()));
    siblings.removeIf(role -> role.roleId().equals(target.roleId()));
    int index = Math.max(0, Math.min(requestedPosition, siblings.size()));
    siblings.add(index, target);

    Role result = target;
    for (int i = 0; i < siblings.size(); i++) {
      Role saved = roleRepositoryPort.save(siblings.get(i).withPosition(i, actorUsername));
      if (saved.roleId().equals(target.roleId())) {
        result = saved;
      }
    }
    return result;
  }

  private Set<Permission> currentPermissions(Long roleId) {
    Set<Permission> current = EnumSet.noneOf(Permission.class);
    rolePermissionRepositoryPort.findByRoleIdIn(List.of(roleId)).stream()
        .map(RolePermission::permission)
        .forEach(current::add);
    return current;
  }

  /**
   * Deja al rol exactamente con los permisos indicados: otorga los nuevos, revoca los que sobran y
   * reactiva los que ya existían dados de baja, porque esa fila sigue ocupando su clave primaria.
   */
  private Set<Permission> applyPermissions(
      Long roleId, Set<Permission> permissions, String actorUsername) {
    Map<Permission, RolePermission> existing = new HashMap<>();
    rolePermissionRepositoryPort
        .findAnyByRoleId(roleId)
        .forEach(row -> existing.putIfAbsent(row.permission(), row));

    for (Permission permission : permissions) {
      RolePermission current = existing.get(permission);
      if (current == null) {
        rolePermissionRepositoryPort.save(RolePermission.grant(roleId, permission, actorUsername));
      } else if (!current.isActive()) {
        rolePermissionRepositoryPort.save(current.revive(actorUsername));
      }
    }

    existing.values().stream()
        .filter(RolePermission::isActive)
        .filter(row -> !permissions.contains(row.permission()))
        .forEach(row -> rolePermissionRepositoryPort.save(row.revoke(actorUsername)));

    return permissions;
  }
}
