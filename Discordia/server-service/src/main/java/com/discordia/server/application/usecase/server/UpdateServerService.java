package com.discordia.server.application.usecase.server;

import com.discordia.server.application.command.server.UpdateServerCommand;
import com.discordia.server.application.port.in.server.UpdateServerUseCase;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.domain.exception.role.RoleNotFoundException;
import com.discordia.server.domain.exception.role.RoleServerMismatchException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Role;
import com.discordia.server.domain.model.Server;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class UpdateServerService implements UpdateServerUseCase {

  private final ServerRepositoryPort serverRepositoryPort;
  private final RoleRepositoryPort roleRepositoryPort;
  private final ModerationAuditLoggerPort audit;
  private final Clock clock;

  public UpdateServerService(
      ServerRepositoryPort serverRepositoryPort,
      RoleRepositoryPort roleRepositoryPort,
      ModerationAuditLoggerPort audit,
      Clock clock) {
    this.serverRepositoryPort = serverRepositoryPort;
    this.roleRepositoryPort = roleRepositoryPort;
    this.audit = audit;
    this.clock = clock;
  }

  @Override
  public Server execute(UpdateServerCommand command) {
    Server server =
        serverRepositoryPort
            .findById(command.serverId())
            .orElseThrow(
                () ->
                    new ServerNotFoundException("Server not found with id " + command.serverId()));

    if (!server.ownerUsername().equals(command.updatedBy())) {
      throw new ServerAccessDeniedException("Only the server owner can update this server");
    }

    Long newDefaultRoleId = server.defaultRoleId();
    if (command.defaultRoleId() != null) {
      newDefaultRoleId =
          command.defaultRoleId() == 0
              // 0 significa "quitar el rol extra" -> el servidor vuelve a @everyone, que es el
              // rol por defecto de fábrica. Nunca queda en null: todo miembro entra con ese rol.
              ? everyoneRoleId(command.serverId())
              : roleOfThisServer(command.serverId(), command.defaultRoleId());
    }

    String oldName = server.name();
    String newName = command.name() != null ? command.name() : server.name();
    String oldDescription = server.description();
    String newDescription =
        command.description() != null ? command.description() : server.description();
    Long oldDefaultRoleId = server.defaultRoleId();

    Server updated =
        new Server(
            server.serverId(),
            newName,
            newDescription,
            server.ownerUsername(),
            newDefaultRoleId,
            server.createdAt(),
            server.createdBy(),
            Instant.now(),
            command.updatedBy(),
            server.deletedAt(),
            server.deletedBy());

    Server saved = serverRepositoryPort.save(updated);

    // Audit log - solo si hubo cambios
    if (!Objects.equals(oldName, newName)
        || !Objects.equals(oldDescription, newDescription)
        || !Objects.equals(oldDefaultRoleId, newDefaultRoleId)) {
      audit.log(
          ModerationAuditEntry.forServerUpdate(
              server.serverId(),
              command.updatedBy(),
              ModerationAction.SERVER_UPDATED,
              oldName,
              newName,
              oldDescription,
              newDescription,
              oldDefaultRoleId,
              newDefaultRoleId,
              clock.instant()));
    }

    return saved;
  }

  /** El rol {@code @everyone} del servidor, el que recibe todo miembro al entrar. */
  private Long everyoneRoleId(UUID serverId) {
    return roleRepositoryPort.findByServerId(serverId).stream()
        .filter(Role::isEveryoneRole)
        .map(Role::roleId)
        .findFirst()
        .orElseThrow(
            () -> new RoleNotFoundException("Server " + serverId + " has no @everyone role"));
  }

  /** Resuelve el rol a configurar como por defecto, rechazando uno de otro servidor. */
  private Long roleOfThisServer(UUID serverId, Long roleId) {
    Role role =
        roleRepositoryPort
            .findById(roleId)
            .filter(candidate -> candidate.deletedAt() == null)
            .orElseThrow(() -> new RoleNotFoundException("Role not found with id " + roleId));
    if (!role.serverId().equals(serverId)) {
      throw new RoleServerMismatchException("Role " + role.roleId() + " belongs to another server");
    }
    return role.roleId();
  }
}
