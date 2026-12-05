package com.discordia.server.application.usecase.authorization;

import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.EffectivePermissions;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.RolePermission;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerMute;
import com.discordia.server.domain.model.Username;
import java.time.Clock;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Autorización transversal de las operaciones sobre un servidor: moderación de miembros,
 * administración de roles y administración de canales y categorías.
 *
 * <p>Pasa el propietario del servidor, quien tiene {@code administrator} y quien tiene el permiso
 * requerido entre los de sus roles activos; el resto recibe 403.
 */
@Component
public class ServerPermissionVerifier {

  private final ServerMemberRepositoryPort members;
  private final MemberRoleRepositoryPort memberRoles;
  private final RolePermissionRepositoryPort rolePermissions;
  private final ServerMuteRepositoryPort mutes;
  private final ServerRepositoryPort servers;
  private final Clock clock;

  public ServerPermissionVerifier(
      ServerMemberRepositoryPort members,
      MemberRoleRepositoryPort memberRoles,
      RolePermissionRepositoryPort rolePermissions,
      ServerMuteRepositoryPort mutes,
      ServerRepositoryPort servers,
      Clock clock) {
    this.members = members;
    this.memberRoles = memberRoles;
    this.rolePermissions = rolePermissions;
    this.mutes = mutes;
    this.servers = servers;
    this.clock = clock;
  }

  /**
   * Carga el servidor y devuelve el username canónico del actor si puede realizar la operación. Si
   * el servidor no existe lanza {@link ServerNotFoundException} (404) y si no está autorizado
   * {@link ServerAccessDeniedException} (403).
   */
  public String require(UUID serverId, String requesterUsername, Permission required) {
    Server server =
        servers
            .findById(serverId)
            .orElseThrow(() -> new ServerNotFoundException("Server not found with id " + serverId));

    return require(server, requesterUsername, required);
  }

  /**
   * Autoriza a otorgar el permiso {@code administrator} a un rol: solo el propietario del servidor
   * o quien ya tiene {@code administrator}. Sin esta restricción, quien tiene {@code manage_roles}
   * podría crearse a sí mismo el control total del servidor.
   */
  public String requireGrantingAdministrator(UUID serverId, String requesterUsername) {
    return require(serverId, requesterUsername, Permission.ADMINISTRATOR);
  }

  /**
   * Devuelve el username canónico del actor si puede realizar la operación sobre el servidor. Si
   * no, lanza {@link ServerAccessDeniedException}, que el adaptador web traduce a 403.
   */
  public String require(Server server, String requesterUsername, Permission required) {
    String actor = new Username(requesterUsername).value();

    if (server.ownerUsername().equals(actor)) {
      return actor;
    }

    requireMember(server, actor);

    if (!effectivePermissions(server.serverId(), actor).grants(required)) {
      throw new ServerAccessDeniedException(
          "User "
              + actor
              + " lacks the '"
              + required.code()
              + "' permission in server "
              + server.serverId());
    }

    return actor;
  }

  /** Autoriza avisos del servidor al propietario o a un miembro actual. */
  public void requireMembership(UUID serverId, String username) {
    String actor = new Username(username).value();
    Server server =
        servers
            .findById(serverId)
            .orElseThrow(() -> new ServerNotFoundException("Server not found with id " + serverId));
    if (!server.ownerUsername().equals(actor)) {
      requireMember(server, actor);
    }
  }

  private void requireMember(Server server, String actor) {
    if (!members.existsByServerIdAndUsername(server.serverId(), actor)) {
      throw new ServerAccessDeniedException(
          "Only members of server " + server.serverId() + " can perform this action");
    }
  }

  /**
   * Autoriza a conceder un conjunto de permisos a un rol del servidor: cada permiso tiene que estar
   * en el conjunto efectivo del actor, que es la unión de los de todos sus roles.
   *
   * <p>Manda la unión y no el rol que aporta el permiso: con los roles A (arriba) y C (abajo), un
   * permiso que solo trae C sigue siendo del actor y se puede conceder a un rol que queda entre los
   * dos. La posición no agrega nada acá porque la jerarquía ya limita, por otra vía, a qué rol
   * puede tocar cada quien (ver {@link MemberHierarchyChecker}).
   */
  public String requireGrantablePermissions(
      Server server, String requesterUsername, Set<Permission> requested) {
    String actor = new Username(requesterUsername).value();

    if (server.ownerUsername().equals(actor) || requested.isEmpty()) {
      return actor;
    }

    EffectivePermissions held = effectivePermissions(server.serverId(), actor);

    for (Permission permission : requested) {
      if (!held.grants(permission)) {
        throw new ServerAccessDeniedException(
            "User "
                + actor
                + " cannot grant the '"
                + permission.code()
                + "' permission in server "
                + server.serverId()
                + " because none of their roles carries it");
      }
    }

    return actor;
  }

  /**
   * Permisos efectivos de un usuario sobre un servidor, sin exigir un permiso puntual. El
   * propietario recibe {@code administrator} y un no miembro el conjunto vacío. A diferencia de
   * {@link #require(Server, String, Permission)}, nunca lanza 403: expresa el estado para que el
   * consumidor decida.
   */
  public EffectivePermissions permissionsOf(UUID serverId, String username) {
    Server server =
        servers
            .findById(serverId)
            .orElseThrow(() -> new ServerNotFoundException("Server not found with id " + serverId));

    return permissionsOf(server, username);
  }

  /**
   * Permisos efectivos de varios miembros de un servidor, resolviendo asignaciones y permisos de
   * roles en lote. Devuelve una entrada por username normalizado, en el orden recibido y sin
   * repetidos.
   *
   * <p>No verifica membresía: quien llama debe pasar miembros del servidor. El propietario recibe
   * {@code administrator} y los silencios vigentes revocan los mismos permisos que en {@link
   * #permissionsOf(Server, String)}.
   */
  public Map<String, EffectivePermissions> permissionsOfMembers(
      Server server, Collection<String> usernames) {
    Map<String, List<Long>> roleIdsByMember =
        memberRoles.findByServerIdAndDeletedAtIsNull(server.serverId()).stream()
            .collect(
                Collectors.groupingBy(
                    MemberRole::memberUsername,
                    Collectors.mapping(MemberRole::roleId, Collectors.toList())));

    List<Long> roleIds =
        roleIdsByMember.values().stream().flatMap(List::stream).distinct().toList();
    Map<Long, List<Permission>> permissionsByRole =
        rolePermissions.findByRoleIdIn(roleIds).stream()
            .collect(
                Collectors.groupingBy(
                    RolePermission::roleId,
                    Collectors.mapping(RolePermission::permission, Collectors.toList())));

    Set<String> mutedUsernames =
        mutes.findActiveByServerId(server.serverId(), clock.instant()).stream()
            .map(ServerMute::username)
            .collect(Collectors.toSet());

    Map<String, EffectivePermissions> result = new LinkedHashMap<>();
    for (String username : usernames) {
      String member = new Username(username).value();
      if (result.containsKey(member)) {
        continue;
      }
      if (server.ownerUsername().equals(member)) {
        result.put(member, EffectivePermissions.of(EnumSet.of(Permission.ADMINISTRATOR)));
        continue;
      }

      EffectivePermissions permissions =
          EffectivePermissions.of(
              roleIdsByMember.getOrDefault(member, List.of()).stream()
                  .flatMap(roleId -> permissionsByRole.getOrDefault(roleId, List.of()).stream())
                  .toList());
      if (mutedUsernames.contains(member)) {
        permissions = permissions.withoutAll(ServerMute.REVOKED_PERMISSIONS);
      }
      result.put(member, permissions);
    }
    return result;
  }

  /** Variante que reutiliza un servidor ya cargado por el caso de uso. */
  public EffectivePermissions permissionsOf(Server server, String username) {
    String actor = new Username(username).value();

    if (server.ownerUsername().equals(actor)) {
      return EffectivePermissions.of(EnumSet.of(Permission.ADMINISTRATOR));
    }

    if (!members.existsByServerIdAndUsername(server.serverId(), actor)) {
      return EffectivePermissions.none();
    }

    EffectivePermissions permissions = effectivePermissions(server.serverId(), actor);
    // El silencio temporal revoca lo que define el dominio, sin tocar el resto.
    if (isMuted(server.serverId(), actor)) {
      return permissions.withoutAll(ServerMute.REVOKED_PERMISSIONS);
    }
    return permissions;
  }

  /**
   * Si el miembro tiene un silencio vigente ahora mismo. La autorización por canal rearma los
   * permisos desde los roles y sus overrides, así que la consume para volver a aplicar el silencio
   * sobre el resultado ya resuelto.
   */
  public boolean isMuted(UUID serverId, String username) {
    String member = new Username(username).value();
    return mutes.findActive(serverId, member, clock.instant()).isPresent();
  }

  /**
   * Unión de los permisos de los roles vigentes asignados al miembro. Las asignaciones dadas de
   * baja no se consultan, y al eliminar un rol sus asignaciones quedan sin efecto con él, así que
   * no hace falta revisar el estado del rol.
   */
  private EffectivePermissions effectivePermissions(UUID serverId, String username) {
    List<Long> roleIds =
        memberRoles.findByServerIdAndMemberUsernameAndDeletedAtIsNull(serverId, username).stream()
            .map(MemberRole::roleId)
            .toList();

    if (roleIds.isEmpty()) {
      return EffectivePermissions.none();
    }

    return EffectivePermissions.of(
        rolePermissions.findByRoleIdIn(roleIds).stream().map(RolePermission::permission).toList());
  }
}
