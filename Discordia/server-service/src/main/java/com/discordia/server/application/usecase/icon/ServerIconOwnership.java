package com.discordia.server.application.usecase.icon;

import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.Username;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Autoriza los cambios del ícono con la misma regla que editar el servidor: solo el propietario.
 * Bloquea la fila del servidor, así las cargas, aprobaciones y bajas del ícono de un mismo servidor
 * se ordenan y nunca quedan dos íconos vigentes.
 */
@Component
public class ServerIconOwnership {

  private final ServerRepositoryPort servers;

  public ServerIconOwnership(ServerRepositoryPort servers) {
    this.servers = servers;
  }

  /** Devuelve el username normalizado del propietario que actúa. */
  public String requireOwner(UUID serverId, String requesterUsername) {
    Server server = lock(serverId);
    String actor = new Username(requesterUsername).value();
    if (!server.ownerUsername().equals(actor)) {
      throw new ServerAccessDeniedException("Only the server owner can change the server icon");
    }
    return actor;
  }

  public Server lock(UUID serverId) {
    return servers
        .findByIdForUpdate(serverId)
        .orElseThrow(() -> new ServerNotFoundException("Server not found with id " + serverId));
  }
}
