package com.discordia.server.application.usecase.icon;

import com.discordia.server.application.port.in.icon.GetServerIconUploadUseCase;
import com.discordia.server.application.port.out.ServerIconUploadRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.domain.exception.icon.ServerIconNotFoundException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.ServerIconUpload;
import com.discordia.server.domain.model.Username;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Estado de un intento de carga, para que el propietario sepa cuándo se aprobó o se rechazó. */
@Service
public class GetServerIconUploadService implements GetServerIconUploadUseCase {

  private final ServerRepositoryPort servers;
  private final ServerIconUploadRepositoryPort uploads;

  public GetServerIconUploadService(
      ServerRepositoryPort servers, ServerIconUploadRepositoryPort uploads) {
    this.servers = servers;
    this.uploads = uploads;
  }

  @Override
  public ServerIconUpload execute(UUID serverId, UUID uploadId, String requesterUsername) {
    var server =
        servers
            .findById(serverId)
            .orElseThrow(() -> new ServerNotFoundException("Server not found with id " + serverId));
    if (!server.ownerUsername().equals(new Username(requesterUsername).value())) {
      throw new ServerAccessDeniedException("Only the server owner can change the server icon");
    }
    return uploads
        .findByIdAndServerId(uploadId, serverId)
        .orElseThrow(() -> new ServerIconNotFoundException("Server icon upload not found"));
  }
}
