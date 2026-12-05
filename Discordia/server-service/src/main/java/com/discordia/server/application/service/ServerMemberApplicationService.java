package com.discordia.server.application.service;

import com.discordia.server.application.command.member.KickMemberCommand;
import com.discordia.server.application.command.member.LeaveServerCommand;
import com.discordia.server.application.command.member.ListServerMembersByRoleCommand;
import com.discordia.server.application.command.member.ListServerMembersCommand;
import com.discordia.server.application.command.server.GetServerCommand;
import com.discordia.server.application.port.in.member.KickMemberUseCase;
import com.discordia.server.application.port.in.member.LeaveServerUseCase;
import com.discordia.server.application.port.in.member.ListServerMembersByRoleUseCase;
import com.discordia.server.application.port.in.member.ListServerMembersUseCase;
import com.discordia.server.application.port.in.server.GetServerUseCase;
import com.discordia.server.domain.model.ServerMember;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ServerMemberApplicationService {

  private final GetServerUseCase getServerUseCase;
  private final ListServerMembersUseCase listServerMembersUseCase;
  private final ListServerMembersByRoleUseCase listServerMembersByRoleUseCase;
  private final KickMemberUseCase kickMemberUseCase;
  private final LeaveServerUseCase leaveServerUseCase;

  public ServerMemberApplicationService(
      GetServerUseCase getServerUseCase,
      ListServerMembersUseCase listServerMembersUseCase,
      ListServerMembersByRoleUseCase listServerMembersByRoleUseCase,
      KickMemberUseCase kickMemberUseCase,
      LeaveServerUseCase leaveServerUseCase) {
    this.getServerUseCase = getServerUseCase;
    this.listServerMembersUseCase = listServerMembersUseCase;
    this.listServerMembersByRoleUseCase = listServerMembersByRoleUseCase;
    this.kickMemberUseCase = kickMemberUseCase;
    this.leaveServerUseCase = leaveServerUseCase;
  }

  /**
   * Lista las membresías del servidor. Con {@code roleId} nulo devuelve todas; con un rol, solo los
   * miembros que lo tienen asignado.
   */
  @Transactional(readOnly = true)
  public List<ServerMember> listMembers(UUID serverId, Long roleId) {
    getServerUseCase.execute(new GetServerCommand(serverId));
    if (roleId == null) {
      return listServerMembersUseCase.execute(new ListServerMembersCommand(serverId));
    }
    return listServerMembersByRoleUseCase.execute(
        new ListServerMembersByRoleCommand(serverId, roleId));
  }

  /** Expulsa a un miembro con el permiso {@code kick_members}. No impide volver a entrar. */
  @Transactional
  public void kickMember(UUID serverId, String memberUsername, String requesterUsername) {
    kickMember(serverId, memberUsername, null, null, requesterUsername);
  }

  @Transactional
  public void kickMember(
      UUID serverId,
      String memberUsername,
      String reason,
      Long reportId,
      String requesterUsername) {
    kickMemberUseCase.execute(
        new KickMemberCommand(serverId, memberUsername, reason, reportId), requesterUsername);
  }

  /** El usuario autenticado abandona el servidor. El propietario no puede salir. */
  @Transactional
  public void leaveServer(UUID serverId, String username) {
    leaveServerUseCase.execute(new LeaveServerCommand(serverId, username));
  }
}
