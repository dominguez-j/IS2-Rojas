package com.discordia.server.application.usecase.icon;

import com.discordia.server.application.port.in.icon.ListServerIconsUseCase;
import com.discordia.server.application.port.out.ServerIconUploadRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.result.icon.ServerIconView;
import com.discordia.server.domain.model.Username;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Íconos de los servidores del usuario, para la barra lateral. Va aparte de la lista de servidores
 * para no firmar URLs en cada consulta de servidores; los servidores sin ícono no aparecen.
 */
@Service
public class ListServerIconsService implements ListServerIconsUseCase {

  private final ServerMemberRepositoryPort members;
  private final ServerIconUploadRepositoryPort uploads;
  private final ServerIconViews views;

  public ListServerIconsService(
      ServerMemberRepositoryPort members,
      ServerIconUploadRepositoryPort uploads,
      ServerIconViews views) {
    this.members = members;
    this.uploads = uploads;
    this.views = views;
  }

  @Override
  public List<ServerIconView> execute(String requesterUsername) {
    var serverIds = members.findActiveServerIdsByUsername(new Username(requesterUsername).value());
    if (serverIds.isEmpty()) return List.of();
    return uploads.findCurrentByServerIds(serverIds).stream().map(views::compact).toList();
  }
}
