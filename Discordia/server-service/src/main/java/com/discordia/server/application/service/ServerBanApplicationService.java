package com.discordia.server.application.service;

import com.discordia.server.application.command.member.BanMemberCommand;
import com.discordia.server.application.command.member.ListServerBansCommand;
import com.discordia.server.application.command.member.UnbanMemberCommand;
import com.discordia.server.application.port.in.member.BanMemberUseCase;
import com.discordia.server.application.port.in.member.ListServerBansUseCase;
import com.discordia.server.application.port.in.member.UnbanMemberUseCase;
import com.discordia.server.domain.model.ServerBan;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Frontera transaccional de los bans. Banear es quitar la membresía y dejar el registro que bloquea
 * el reingreso en la misma transacción, para que nunca quede una membresía viva con un ban.
 */
@Service
public class ServerBanApplicationService {

  private final BanMemberUseCase banMemberUseCase;
  private final UnbanMemberUseCase unbanMemberUseCase;
  private final ListServerBansUseCase listServerBansUseCase;

  public ServerBanApplicationService(
      BanMemberUseCase banMemberUseCase,
      UnbanMemberUseCase unbanMemberUseCase,
      ListServerBansUseCase listServerBansUseCase) {
    this.banMemberUseCase = banMemberUseCase;
    this.unbanMemberUseCase = unbanMemberUseCase;
    this.listServerBansUseCase = listServerBansUseCase;
  }

  @Transactional
  public void banMember(UUID serverId, String memberUsername, String requesterUsername) {
    banMember(serverId, memberUsername, null, null, requesterUsername);
  }

  @Transactional
  public void banMember(
      UUID serverId,
      String memberUsername,
      String reason,
      Long reportId,
      String requesterUsername) {
    banMemberUseCase.execute(
        new BanMemberCommand(serverId, memberUsername, reason, reportId), requesterUsername);
  }

  @Transactional
  public void unbanMember(UUID serverId, String memberUsername, String requesterUsername) {
    unbanMemberUseCase.execute(new UnbanMemberCommand(serverId, memberUsername), requesterUsername);
  }

  /** Bans vigentes del servidor, del más reciente al más antiguo. Requiere {@code ban_members}. */
  @Transactional(readOnly = true)
  public List<ServerBan> listBans(UUID serverId, String requesterUsername) {
    return listServerBansUseCase.execute(new ListServerBansCommand(serverId), requesterUsername);
  }
}
