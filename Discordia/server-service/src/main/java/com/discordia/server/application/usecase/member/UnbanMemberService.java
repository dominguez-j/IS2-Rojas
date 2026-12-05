package com.discordia.server.application.usecase.member;

import com.discordia.server.application.command.member.UnbanMemberCommand;
import com.discordia.server.application.port.in.member.UnbanMemberUseCase;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerBanRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.member.BanNotFoundException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.Username;
import java.time.Clock;
import org.springframework.stereotype.Service;

/** Levanta un ban: elimina el registro que bloqueaba el ingreso por invitación. */
@Service
public class UnbanMemberService implements UnbanMemberUseCase {

  private final ServerRepositoryPort servers;
  private final ServerBanRepositoryPort bans;
  private final ServerPermissionVerifier permissionVerifier;
  private final ModerationAuditLoggerPort audit;
  private final Clock clock;

  public UnbanMemberService(
      ServerRepositoryPort servers,
      ServerBanRepositoryPort bans,
      ServerPermissionVerifier permissionVerifier,
      ModerationAuditLoggerPort audit,
      Clock clock) {
    this.servers = servers;
    this.bans = bans;
    this.permissionVerifier = permissionVerifier;
    this.audit = audit;
    this.clock = clock;
  }

  @Override
  public void execute(UnbanMemberCommand command, String requesterUsername) {
    Server server =
        servers
            .findById(command.serverId())
            .orElseThrow(
                () ->
                    new ServerNotFoundException("Server not found with id " + command.serverId()));

    String actor = permissionVerifier.require(server, requesterUsername, Permission.BAN_MEMBERS);
    String target = new Username(command.memberUsername()).value();

    if (!bans.existsByServerIdAndUsername(server.serverId(), target)) {
      throw new BanNotFoundException(
          "User " + target + " is not banned from server " + server.serverId());
    }

    bans.delete(server.serverId(), target);
    audit.log(
        ModerationAuditEntry.of(
            server.serverId(), actor, ModerationAction.UNBAN, target, clock.instant()));
  }
}
