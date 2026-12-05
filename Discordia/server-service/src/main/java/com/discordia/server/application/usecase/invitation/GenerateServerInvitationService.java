package com.discordia.server.application.usecase.invitation;

import com.discordia.server.application.command.invitation.GenerateServerInvitationCommand;
import com.discordia.server.application.port.in.invitation.GenerateServerInvitationUseCase;
import com.discordia.server.application.port.out.InvitationTokenGenerator;
import com.discordia.server.application.port.out.InvitationTokenHasher;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerInvitationRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.invitation.GeneratedServerInvitation;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerInvitation;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GenerateServerInvitationService implements GenerateServerInvitationUseCase {
  static final Duration DEFAULT_MAX_AGE = Duration.ofDays(7);

  private final ServerRepositoryPort servers;
  private final ServerMemberRepositoryPort members;
  private final ServerInvitationRepositoryPort invitations;
  private final InvitationTokenGenerator tokenGenerator;
  private final InvitationTokenHasher tokenHasher;
  private final Clock clock;
  private final ModerationAuditLoggerPort audit;

  public GenerateServerInvitationService(
      ServerRepositoryPort servers,
      ServerMemberRepositoryPort members,
      ServerInvitationRepositoryPort invitations,
      InvitationTokenGenerator tokenGenerator,
      InvitationTokenHasher tokenHasher,
      Clock clock,
      ModerationAuditLoggerPort audit) {
    this.servers = servers;
    this.members = members;
    this.invitations = invitations;
    this.tokenGenerator = tokenGenerator;
    this.tokenHasher = tokenHasher;
    this.clock = clock;
    this.audit = audit;
  }

  @Override
  @Transactional
  public GeneratedServerInvitation execute(GenerateServerInvitationCommand command) {
    Server server =
        servers
            .findById(command.serverId())
            .orElseThrow(
                () ->
                    new ServerNotFoundException("Server not found with id " + command.serverId()));

    // Mientras no existan roles, cualquier miembro del servidor puede invitar.
    boolean isOwner = server.ownerUsername().equals(command.username());
    if (!isOwner && !members.existsByServerIdAndUsername(command.serverId(), command.username())) {
      throw new ServerAccessDeniedException(
          "Only members of server " + command.serverId() + " can create invitations");
    }

    String token = tokenGenerator.generate();
    ServerInvitation invitation =
        ServerInvitation.issue(
            UUID.randomUUID(),
            command.serverId(),
            tokenHasher.hash(token),
            command.username(),
            clock.instant(),
            maxAge(command.maxAgeSeconds()),
            maxUses(command.maxUses()));

    ServerInvitation saved = invitations.save(invitation);

    // Audit log: generación de invitación.
    audit.log(
        ModerationAuditEntry.forInvitationAction(
            saved.serverId(),
            saved.createdBy(),
            ModerationAction.INVITATION_GENERATED,
            saved.createdAt()));

    return new GeneratedServerInvitation(token, saved);
  }

  private static Duration maxAge(Long maxAgeSeconds) {
    if (maxAgeSeconds == null) {
      return DEFAULT_MAX_AGE;
    }
    return maxAgeSeconds == 0 ? null : Duration.ofSeconds(maxAgeSeconds);
  }

  private static Integer maxUses(Integer maxUses) {
    return maxUses == null || maxUses == 0 ? null : maxUses;
  }
}
