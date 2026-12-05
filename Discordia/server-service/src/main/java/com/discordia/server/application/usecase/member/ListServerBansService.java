package com.discordia.server.application.usecase.member;

import com.discordia.server.application.command.member.ListServerBansCommand;
import com.discordia.server.application.port.in.member.ListServerBansUseCase;
import com.discordia.server.application.port.out.ServerBanRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.ServerBan;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Lista los bans vigentes de un servidor, del más reciente al más antiguo. Exige el permiso {@code
 * ban_members} (o ser propietario), el mismo requisito que banear y levantar un ban: la lista
 * expone a quién se le bloqueó el ingreso, así que la protección vive acá y no en el cliente.
 */
@Service
public class ListServerBansService implements ListServerBansUseCase {

  private final ServerBanRepositoryPort bans;
  private final ServerPermissionVerifier permissionVerifier;

  public ListServerBansService(
      ServerBanRepositoryPort bans, ServerPermissionVerifier permissionVerifier) {
    this.bans = bans;
    this.permissionVerifier = permissionVerifier;
  }

  @Override
  public List<ServerBan> execute(ListServerBansCommand command, String requesterUsername) {
    permissionVerifier.require(command.serverId(), requesterUsername, Permission.BAN_MEMBERS);
    return bans.findByServerId(command.serverId());
  }
}
