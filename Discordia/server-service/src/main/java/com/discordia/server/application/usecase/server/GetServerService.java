package com.discordia.server.application.usecase.server;

import com.discordia.server.application.command.server.GetServerCommand;
import com.discordia.server.application.port.in.server.GetServerUseCase;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.Server;
import org.springframework.stereotype.Service;

@Service
public class GetServerService implements GetServerUseCase {

  private final ServerRepositoryPort serverRepositoryPort;

  public GetServerService(ServerRepositoryPort serverRepositoryPort) {
    this.serverRepositoryPort = serverRepositoryPort;
  }

  @Override
  public Server execute(GetServerCommand command) {
    return serverRepositoryPort
        .findById(command.serverId())
        .orElseThrow(
            () -> new ServerNotFoundException("Server not found with id " + command.serverId()));
  }
}
