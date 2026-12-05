package com.discordia.server.application.usecase.authorization;

import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.domain.exception.member.MemberHierarchyViolationException;
import com.discordia.server.domain.exception.role.RoleHierarchyViolationException;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.Role;
import com.discordia.server.domain.model.Server;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Jerarquía de roles para moderación: solo se puede expulsar o banear a quien tiene un rol
 * estrictamente inferior al del actor.
 *
 * <p>El propietario del servidor queda por encima de cualquier rol y por eso siempre puede moderar.
 * Entre el resto de miembros manda la posición más alta que tengan asignada, y comparar solo los
 * roles propios (excluido {@code @everyone}) hace que un moderador sin rol propio siga por encima
 * de quien únicamente tiene el rol por defecto.
 */
@Component
public class MemberHierarchyChecker {

  private final MemberRoleRepositoryPort memberRoles;
  private final RoleRepositoryPort roles;

  public MemberHierarchyChecker(MemberRoleRepositoryPort memberRoles, RoleRepositoryPort roles) {
    this.memberRoles = memberRoles;
    this.roles = roles;
  }

  /**
   * Verifica que el actor pueda moderar al target según la jerarquía de roles. Si el target tiene
   * un rol igual o superior al del actor lanza {@link MemberHierarchyViolationException}.
   *
   * <p>El actor ya está autorizado a moderar cuando llega acá, así que un fallo acá es siempre por
   * jerarquía.
   */
  public void ensureCanModerate(Server server, String actorUsername, String targetUsername) {
    if (server.ownerUsername().equals(actorUsername)) {
      return;
    }

    UUID serverId = server.serverId();
    int actorHighest = highestPosition(serverId, actorUsername);
    int targetHighest = highestPosition(serverId, targetUsername);

    if (targetHighest >= actorHighest) {
      throw new MemberHierarchyViolationException(
          "Cannot moderate a member with an equal or higher role in the hierarchy");
    }
  }

  /**
   * Verifica que el actor pueda administrar un rol: renombrarlo, recolorearlo, cambiarle los
   * permisos, moverlo o borrarlo. Solo se rechaza cuando el rol está por encima del actor: tocar un
   * rol propio sí se permite, para que un administrador pueda bajarse a sí mismo. A igual posición
   * tampoco se rechaza, porque las posiciones son únicas por rol y eso solo puede ser el rol propio
   * del actor.
   *
   * <p>El propietario está por encima de cualquier rol y no se le restringe.
   */
  public void ensureCanReorderRole(Server server, String actorUsername, Role target) {
    if (server.ownerUsername().equals(actorUsername)) {
      return;
    }

    int actorHighest = highestPosition(server.serverId(), actorUsername);

    if (target.position() > actorHighest) {
      throw new RoleHierarchyViolationException(
          "Cannot edit a role that is above your own in the hierarchy");
    }
  }

  /**
   * Verifica que el actor pueda mover un rol a {@code requestedPosition} sin que termine a la par o
   * por encima de su propio rol más alto. {@link #ensureCanReorderRole} solo mira dónde está el rol
   * hoy; sin este chequeo alguien podía subir su propio rol por encima de otros y después moderar a
   * quienes originalmente estaban más arriba.
   *
   * <p>El rol propio más alto puede bajar o quedarse donde está, pero no subir. Cualquier otro rol
   * tiene que quedar estrictamente por debajo de él. Las posiciones son contiguas (0..n-1) porque
   * crear y reordenar renumeran todo, así que la posición final es el índice pedido acotado al
   * rango válido, igual que en el reordenamiento.
   *
   * <p>El propietario está por encima de cualquier rol y no se le restringe.
   */
  public void ensureCanMoveRole(
      Server server, String actorUsername, Role target, int requestedPosition) {
    if (server.ownerUsername().equals(actorUsername)) {
      return;
    }

    int actorHighest = highestPosition(server.serverId(), actorUsername);
    int lastPosition = roles.findByServerId(server.serverId()).size() - 1;
    int finalPosition = Math.max(0, Math.min(requestedPosition, lastPosition));
    // Si el rol que se mueve es el propio más alto, puede quedar en su lugar. Si es otro, al
    // sacarlo de debajo del rol del actor ese rol baja un lugar, y el movido tiene que quedar
    // debajo de esa nueva posición.
    int limit = target.position() == actorHighest ? actorHighest : actorHighest - 1;

    if (finalPosition > limit) {
      throw new RoleHierarchyViolationException(
          "Cannot move a role to or above your own highest role in the hierarchy");
    }
  }

  /**
   * Verifica que el actor pueda asignar o quitar {@code role} a un miembro: el rol tiene que estar
   * estrictamente por debajo del rol más alto del actor. Si no, alguien con {@code manage_roles}
   * podría darse (o darle a otro) un rol más poderoso que el suyo, o sacárselo a quien lo tiene.
   *
   * <p>El propietario está por encima de cualquier rol y no se le restringe.
   */
  public void ensureCanManageMemberRole(Server server, String actorUsername, Role role) {
    if (server.ownerUsername().equals(actorUsername)) {
      return;
    }

    if (role.position() >= highestPosition(server.serverId(), actorUsername)) {
      throw new RoleHierarchyViolationException(
          "Cannot assign or remove a role that is not below your own highest role");
    }
  }

  /**
   * Posición más alta entre los roles propios y vigentes del miembro; 0 si no tiene ninguno. Se
   * ignoran los roles dados de baja y {@code @everyone}, que comparte todo el mundo y no expresa
   * jerarquía.
   */
  private int highestPosition(UUID serverId, String username) {
    List<MemberRole> assignments =
        memberRoles.findByServerIdAndMemberUsernameAndDeletedAtIsNull(serverId, username);

    return assignments.stream()
        .map(MemberRole::roleId)
        .distinct()
        .map(roles::findById)
        .flatMap(Optional::stream)
        .filter(role -> !role.isEveryoneRole())
        .mapToInt(Role::position)
        .max()
        .orElse(0);
  }
}
