package com.discordia.server.application.usecase.icon;

import com.discordia.server.application.port.in.icon.GetServerIconUseCase;
import com.discordia.server.application.port.out.ServerIconUploadRepositoryPort;
import com.discordia.server.application.result.icon.ServerIconView;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Ícono vigente de un servidor, con el original y la miniatura, para sus miembros. */
@Service
public class GetServerIconService implements GetServerIconUseCase {

  private final ServerPermissionVerifier permissionVerifier;
  private final ServerIconUploadRepositoryPort uploads;
  private final ServerIconViews views;

  public GetServerIconService(
      ServerPermissionVerifier permissionVerifier,
      ServerIconUploadRepositoryPort uploads,
      ServerIconViews views) {
    this.permissionVerifier = permissionVerifier;
    this.uploads = uploads;
    this.views = views;
  }

  @Override
  public Optional<ServerIconView> execute(UUID serverId, String requesterUsername) {
    permissionVerifier.requireMembership(serverId, requesterUsername);
    return uploads.findCurrentByServerId(serverId).map(views::full);
  }
}
