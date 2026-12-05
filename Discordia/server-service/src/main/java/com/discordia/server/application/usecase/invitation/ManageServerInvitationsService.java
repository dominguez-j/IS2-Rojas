package com.discordia.server.application.usecase.invitation;

import com.discordia.server.application.command.invitation.ListActiveServerInvitationsCommand;
import com.discordia.server.application.command.invitation.RevokeServerInvitationCommand;
import com.discordia.server.application.port.in.invitation.ListActiveServerInvitationsUseCase;
import com.discordia.server.application.port.in.invitation.RevokeServerInvitationUseCase;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerInvitationRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.domain.exception.server.InvitationNotFoundException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.ServerInvitation;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ManageServerInvitationsService
    implements ListActiveServerInvitationsUseCase, RevokeServerInvitationUseCase {
  private final ServerInvitationRepositoryPort invitations;
  private final ServerMemberRepositoryPort members;
  private final ServerRepositoryPort servers;
  private final Clock clock;
  private final ModerationAuditLoggerPort audit;

  public ManageServerInvitationsService(
      ServerInvitationRepositoryPort invitations,
      ServerMemberRepositoryPort members,
      ServerRepositoryPort servers,
      Clock clock,
      ModerationAuditLoggerPort audit) {
    this.invitations = invitations;
    this.members = members;
    this.servers = servers;
    this.clock = clock;
    this.audit = audit;
  }

  @Override
  @Transactional(readOnly = true)
  public List<ServerInvitation> execute(ListActiveServerInvitationsCommand command) {
    requireMembership(command.serverId(), command.username());
    var now = clock.instant();
    return invitations.findAllByServerId(command.serverId()).stream()
        .filter(invitation -> invitation.isUsableAt(now))
        .toList();
  }

  @Override
  @Transactional
  public void execute(RevokeServerInvitationCommand command) {
    requireMembership(command.serverId(), command.username());
    ServerInvitation invitation =
        invitations
            .findByIdAndServerIdForUpdate(command.invitationId(), command.serverId())
            .orElseThrow(InvitationNotFoundException::new);
    ServerInvitation revoked = invitation.revokeAt(clock.instant());
    invitations.save(revoked);

    // Audit log: revocación de invitación.
    audit.log(
        ModerationAuditEntry.forInvitationAction(
            revoked.serverId(),
            command.username(),
            ModerationAction.INVITATION_REVOKED,
            revoked.revokedAt()));
  }

  private void requireMembership(UUID serverId, String username) {
    servers
        .findById(serverId)
        .orElseThrow(() -> new ServerNotFoundException("Server not found with id " + serverId));

    if (!members.existsByServerIdAndUsername(serverId, username)) {
      throw new ServerAccessDeniedException(
          "Only members of server " + serverId + " can manage invitations");
    }
  }
}
