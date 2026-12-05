package com.discordia.server.application.usecase.server;

import com.discordia.server.application.command.server.ListServersByUserCommand;
import com.discordia.server.application.port.in.server.ListServersByUserUseCase;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerMember;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class ListServersByUserService implements ListServersByUserUseCase {

  private final ServerMemberRepositoryPort serverMemberRepositoryPort;
  private final ServerRepositoryPort serverRepositoryPort;

  public ListServersByUserService(
      ServerMemberRepositoryPort serverMemberRepositoryPort,
      ServerRepositoryPort serverRepositoryPort) {
    this.serverMemberRepositoryPort = serverMemberRepositoryPort;
    this.serverRepositoryPort = serverRepositoryPort;
  }

  @Override
  public List<Server> execute(ListServersByUserCommand command) {
    List<UUID> serverIds =
        serverMemberRepositoryPort.findByUsername(command.username()).stream()
            .map(ServerMember::serverId)
            .toList();

    if (serverIds.isEmpty()) {
      return List.of();
    }

    return serverRepositoryPort.findAllActiveByIdIn(serverIds);
  }
}
