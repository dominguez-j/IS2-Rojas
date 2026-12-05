package com.discordia.server.application.usecase.member;

import com.discordia.server.application.command.member.ListMutedMembersCommand;
import com.discordia.server.application.port.in.member.ListMutedMembersUseCase;
import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.ServerMute;
import java.time.Clock;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Lista los silencios vigentes de un servidor, del más reciente al más antiguo. Exige el permiso
 * {@code mute_members} (o ser propietario), el mismo requisito que silenciar y levantar el
 * silencio.
 */
@Service
public class ListMutedMembersService implements ListMutedMembersUseCase {

  private final ServerMuteRepositoryPort mutes;
  private final ServerPermissionVerifier permissionVerifier;
  private final Clock clock;

  public ListMutedMembersService(
      ServerMuteRepositoryPort mutes, ServerPermissionVerifier permissionVerifier, Clock clock) {
    this.mutes = mutes;
    this.permissionVerifier = permissionVerifier;
    this.clock = clock;
  }

  @Override
  public List<ServerMute> execute(ListMutedMembersCommand command, String requesterUsername) {
    permissionVerifier.require(command.serverId(), requesterUsername, Permission.MUTE_MEMBERS);
    return mutes.findActiveByServerId(command.serverId(), clock.instant());
  }
}
