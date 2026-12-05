package com.discordia.server.application.usecase.member;

import com.discordia.server.application.command.member.UnmuteMemberCommand;
import com.discordia.server.application.event.AuthorizationChangeReason;
import com.discordia.server.application.port.in.member.UnmuteMemberUseCase;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.service.AuthorizationChangeNotifier;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.member.MuteNotFoundException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.Username;
import java.time.Clock;
import org.springframework.stereotype.Service;

/** Levanta el silencio de un miembro antes de que venza. */
@Service
public class UnmuteMemberService implements UnmuteMemberUseCase {

  private final ServerRepositoryPort servers;
  private final ServerMuteRepositoryPort mutes;
  private final ServerPermissionVerifier permissionVerifier;
  private final ModerationAuditLoggerPort audit;
  private final AuthorizationChangeNotifier notifier;
  private final Clock clock;

  public UnmuteMemberService(
      ServerRepositoryPort servers,
      ServerMuteRepositoryPort mutes,
      ServerPermissionVerifier permissionVerifier,
      ModerationAuditLoggerPort audit,
      AuthorizationChangeNotifier notifier,
      Clock clock) {
    this.servers = servers;
    this.mutes = mutes;
    this.permissionVerifier = permissionVerifier;
    this.audit = audit;
    this.notifier = notifier;
    this.clock = clock;
  }

  @Override
  public void execute(UnmuteMemberCommand command, String requesterUsername) {
    Server server =
        servers
            .findById(command.serverId())
            .orElseThrow(
                () ->
                    new ServerNotFoundException("Server not found with id " + command.serverId()));

    String actor = permissionVerifier.require(server, requesterUsername, Permission.MUTE_MEMBERS);
    String target = new Username(command.memberUsername()).value();

    if (!mutes.existsByServerIdAndUsername(server.serverId(), target)) {
      throw new MuteNotFoundException(
          "User " + target + " is not muted in server " + server.serverId());
    }

    mutes.delete(server.serverId(), target);
    audit.log(
        ModerationAuditEntry.of(
            server.serverId(), actor, ModerationAction.UNMUTE, target, clock.instant()));
    notifier.userChanged(server.serverId(), target, AuthorizationChangeReason.MEMBER_UNMUTED);
  }
}
