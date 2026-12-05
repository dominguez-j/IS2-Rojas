package com.discordia.server.application.usecase.server;

import com.discordia.server.application.command.server.GetServerDetailCommand;
import com.discordia.server.application.port.in.server.GetServerDetailUseCase;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.server.ServerWithPermissions;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.Server;
import org.springframework.stereotype.Service;

/**
 * Detalle del servidor para el usuario autenticado. Los permisos efectivos salen del mismo
 * verificador que usa la autorización de todos los casos de uso: el propietario ve {@code
 * administrator}, un no miembro ve la lista vacía y nunca recibe 403, para que la vista pública del
 * servidor siga funcionando.
 */
@Service
public class GetServerDetailService implements GetServerDetailUseCase {

  private final ServerRepositoryPort serverRepositoryPort;
  private final ServerPermissionVerifier permissionVerifier;

  public GetServerDetailService(
      ServerRepositoryPort serverRepositoryPort, ServerPermissionVerifier permissionVerifier) {
    this.serverRepositoryPort = serverRepositoryPort;
    this.permissionVerifier = permissionVerifier;
  }

  @Override
  public ServerWithPermissions execute(GetServerDetailCommand command) {
    Server server =
        serverRepositoryPort
            .findById(command.serverId())
            .orElseThrow(
                () ->
                    new ServerNotFoundException("Server not found with id " + command.serverId()));
    return new ServerWithPermissions(
        server, permissionVerifier.permissionsOf(server, command.username()));
  }
}
