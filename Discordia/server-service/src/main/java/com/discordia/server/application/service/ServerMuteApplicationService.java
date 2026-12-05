package com.discordia.server.application.service;

import com.discordia.server.application.command.member.ListMutedMembersCommand;
import com.discordia.server.application.command.member.MuteMemberCommand;
import com.discordia.server.application.command.member.UnmuteMemberCommand;
import com.discordia.server.application.port.in.member.ListMutedMembersUseCase;
import com.discordia.server.application.port.in.member.MuteMemberUseCase;
import com.discordia.server.application.port.in.member.UnmuteMemberUseCase;
import com.discordia.server.domain.model.ServerMute;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Frontera transaccional de los silencios temporales de miembros. */
@Service
public class ServerMuteApplicationService {

  private final MuteMemberUseCase muteMemberUseCase;
  private final UnmuteMemberUseCase unmuteMemberUseCase;
  private final ListMutedMembersUseCase listMutedMembersUseCase;

  public ServerMuteApplicationService(
      MuteMemberUseCase muteMemberUseCase,
      UnmuteMemberUseCase unmuteMemberUseCase,
      ListMutedMembersUseCase listMutedMembersUseCase) {
    this.muteMemberUseCase = muteMemberUseCase;
    this.unmuteMemberUseCase = unmuteMemberUseCase;
    this.listMutedMembersUseCase = listMutedMembersUseCase;
  }

  @Transactional
  public ServerMute muteMember(
      UUID serverId, String memberUsername, long durationSeconds, String requesterUsername) {
    return muteMemberUseCase.execute(
        new MuteMemberCommand(serverId, memberUsername, durationSeconds), requesterUsername);
  }

  @Transactional
  public ServerMute muteMember(
      UUID serverId,
      String memberUsername,
      long durationSeconds,
      String reason,
      Long reportId,
      String requesterUsername) {
    return muteMemberUseCase.execute(
        new MuteMemberCommand(serverId, memberUsername, durationSeconds, reason, reportId),
        requesterUsername);
  }

  @Transactional
  public void unmuteMember(UUID serverId, String memberUsername, String requesterUsername) {
    unmuteMemberUseCase.execute(
        new UnmuteMemberCommand(serverId, memberUsername), requesterUsername);
  }

  /**
   * Silencios vigentes del servidor, del más reciente al más antiguo. Requiere {@code
   * mute_members}.
   */
  @Transactional(readOnly = true)
  public List<ServerMute> listMutedMembers(UUID serverId, String requesterUsername) {
    return listMutedMembersUseCase.execute(
        new ListMutedMembersCommand(serverId), requesterUsername);
  }
}
