package com.discordia.server.application.service;

import com.discordia.server.application.command.server.CreateServerCommand;
import com.discordia.server.application.command.server.DeleteServerCommand;
import com.discordia.server.application.command.server.GetServerCommand;
import com.discordia.server.application.command.server.GetServerDetailCommand;
import com.discordia.server.application.command.server.ListServersByUserCommand;
import com.discordia.server.application.command.server.UpdateServerCommand;
import com.discordia.server.application.port.in.server.CreateServerUseCase;
import com.discordia.server.application.port.in.server.DeleteServerUseCase;
import com.discordia.server.application.port.in.server.GetServerDetailUseCase;
import com.discordia.server.application.port.in.server.GetServerUseCase;
import com.discordia.server.application.port.in.server.ListServersByUserUseCase;
import com.discordia.server.application.port.in.server.UpdateServerUseCase;
import com.discordia.server.application.result.server.ServerWithPermissions;
import com.discordia.server.domain.model.Server;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ServerApplicationService {

  private final CreateServerUseCase createServerUseCase;
  private final GetServerUseCase getServerUseCase;
  private final GetServerDetailUseCase getServerDetailUseCase;
  private final ListServersByUserUseCase listServersByUserUseCase;
  private final UpdateServerUseCase updateServerUseCase;
  private final DeleteServerUseCase deleteServerUseCase;

  public ServerApplicationService(
      CreateServerUseCase createServerUseCase,
      GetServerUseCase getServerUseCase,
      GetServerDetailUseCase getServerDetailUseCase,
      ListServersByUserUseCase listServersByUserUseCase,
      UpdateServerUseCase updateServerUseCase,
      DeleteServerUseCase deleteServerUseCase) {
    this.createServerUseCase = createServerUseCase;
    this.getServerUseCase = getServerUseCase;
    this.getServerDetailUseCase = getServerDetailUseCase;
    this.listServersByUserUseCase = listServersByUserUseCase;
    this.updateServerUseCase = updateServerUseCase;
    this.deleteServerUseCase = deleteServerUseCase;
  }

  @Transactional
  public Server createServer(String name, String description, String ownerUsername) {
    CreateServerCommand command = new CreateServerCommand(name, description, ownerUsername);
    return createServerUseCase.execute(command);
  }

  @Transactional(readOnly = true)
  public Server getServer(UUID serverId) {
    return getServerUseCase.execute(new GetServerCommand(serverId));
  }

  @Transactional(readOnly = true)
  public ServerWithPermissions getServerDetail(UUID serverId, String requesterUsername) {
    return getServerDetailUseCase.execute(new GetServerDetailCommand(serverId, requesterUsername));
  }

  @Transactional(readOnly = true)
  public List<Server> listServersByUser(String username) {
    return listServersByUserUseCase.execute(new ListServersByUserCommand(username));
  }

  @Transactional
  public Server updateServer(
      UUID serverId,
      String name,
      String description,
      Long defaultRoleId,
      String requesterUsername) {
    UpdateServerCommand command =
        new UpdateServerCommand(serverId, name, description, defaultRoleId, requesterUsername);
    return updateServerUseCase.execute(command);
  }

  @Transactional
  public void deleteServer(UUID serverId, String requesterUsername) {
    deleteServerUseCase.execute(new DeleteServerCommand(serverId, requesterUsername));
  }
}
