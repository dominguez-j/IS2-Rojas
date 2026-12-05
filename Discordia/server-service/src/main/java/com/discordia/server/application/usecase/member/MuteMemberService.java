package com.discordia.server.application.usecase.member;

import com.discordia.server.application.command.member.MuteMemberCommand;
import com.discordia.server.application.event.AuthorizationChangeReason;
import com.discordia.server.application.port.in.member.MuteMemberUseCase;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.service.AuthorizationChangeNotifier;
import com.discordia.server.application.usecase.authorization.MemberHierarchyChecker;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.member.MemberNotFoundException;
import com.discordia.server.domain.exception.member.OwnerCannotBeRemovedFromServerException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerMute;
import com.discordia.server.domain.model.Username;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;

/**
 * Silencia temporalmente a un miembro: impide enviar mensajes hasta que la duración venza, sin
 * expulsarlo del servidor. Para levantar el silencio antes está {@link UnmuteMemberService}.
 */
@Service
public class MuteMemberService implements MuteMemberUseCase {

  private final ServerRepositoryPort servers;
  private final ServerMemberRepositoryPort members;
  private final ServerMuteRepositoryPort mutes;
  private final ServerPermissionVerifier permissionVerifier;
  private final MemberHierarchyChecker hierarchyChecker;
  private final ModerationAuditLoggerPort audit;
  private final AuthorizationChangeNotifier notifier;
  private final Clock clock;

  public MuteMemberService(
      ServerRepositoryPort servers,
      ServerMemberRepositoryPort members,
      ServerMuteRepositoryPort mutes,
      ServerPermissionVerifier permissionVerifier,
      MemberHierarchyChecker hierarchyChecker,
      ModerationAuditLoggerPort audit,
      AuthorizationChangeNotifier notifier,
      Clock clock) {
    this.servers = servers;
    this.members = members;
    this.mutes = mutes;
    this.permissionVerifier = permissionVerifier;
    this.hierarchyChecker = hierarchyChecker;
    this.audit = audit;
    this.notifier = notifier;
    this.clock = clock;
  }

  @Override
  public ServerMute execute(MuteMemberCommand command, String requesterUsername) {
    Server server =
        servers
            .findById(command.serverId())
            .orElseThrow(
                () ->
                    new ServerNotFoundException("Server not found with id " + command.serverId()));

    String actor = permissionVerifier.require(server, requesterUsername, Permission.MUTE_MEMBERS);
    String target = new Username(command.memberUsername()).value();

    if (actor.equals(target)) {
      throw new ServerAccessDeniedException("A member cannot mute themselves");
    }

    if (server.ownerUsername().equals(target)) {
      throw new OwnerCannotBeRemovedFromServerException(
          "The server owner cannot be muted from the server");
    }

    if (!members.existsByServerIdAndUsername(server.serverId(), target)) {
      throw new MemberNotFoundException(
          "User " + target + " is not a member of server " + server.serverId());
    }

    // CA2: jerarquía — no se puede silenciar a quien tiene un rol igual o superior.
    hierarchyChecker.ensureCanModerate(server, actor, target);

    Instant now = clock.instant();
    Instant mutedUntil = now.plusSeconds(command.durationSeconds());
    ServerMute mute = mutes.save(ServerMute.of(server.serverId(), target, actor, now, mutedUntil));
    audit.log(
        ModerationAuditEntry.of(
            server.serverId(),
            actor,
            ModerationAction.MUTE,
            target,
            now,
            command.reason(),
            command.reportId()));
    notifier.userChanged(server.serverId(), target, AuthorizationChangeReason.MEMBER_MUTED);
    return mute;
  }
}
