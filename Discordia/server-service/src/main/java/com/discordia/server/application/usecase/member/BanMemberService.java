package com.discordia.server.application.usecase.member;

import com.discordia.server.application.command.member.BanMemberCommand;
import com.discordia.server.application.event.AuthorizationChangeReason;
import com.discordia.server.application.port.in.member.BanMemberUseCase;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerBanRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.service.AuthorizationChangeNotifier;
import com.discordia.server.application.usecase.authorization.MemberHierarchyChecker;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.member.MemberAlreadyBannedException;
import com.discordia.server.domain.exception.member.MemberNotFoundException;
import com.discordia.server.domain.exception.member.OwnerCannotBeRemovedFromServerException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerBan;
import com.discordia.server.domain.model.Username;
import java.time.Clock;
import org.springframework.stereotype.Service;

/**
 * Banea a un miembro: quita su membresía y deja un registro de ban que impide volver a entrar por
 * invitación hasta que se levante.
 */
@Service
public class BanMemberService implements BanMemberUseCase {

  private final ServerRepositoryPort servers;
  private final ServerMemberRepositoryPort members;
  private final ServerBanRepositoryPort bans;
  private final ServerPermissionVerifier permissionVerifier;
  private final MemberHierarchyChecker hierarchyChecker;
  private final ModerationAuditLoggerPort audit;
  private final AuthorizationChangeNotifier notifier;
  private final Clock clock;

  public BanMemberService(
      ServerRepositoryPort servers,
      ServerMemberRepositoryPort members,
      ServerBanRepositoryPort bans,
      ServerPermissionVerifier permissionVerifier,
      MemberHierarchyChecker hierarchyChecker,
      ModerationAuditLoggerPort audit,
      AuthorizationChangeNotifier notifier,
      Clock clock) {
    this.servers = servers;
    this.members = members;
    this.bans = bans;
    this.permissionVerifier = permissionVerifier;
    this.hierarchyChecker = hierarchyChecker;
    this.audit = audit;
    this.notifier = notifier;
    this.clock = clock;
  }

  @Override
  public void execute(BanMemberCommand command, String requesterUsername) {
    Server server =
        servers
            .findById(command.serverId())
            .orElseThrow(
                () ->
                    new ServerNotFoundException("Server not found with id " + command.serverId()));

    String actor = permissionVerifier.require(server, requesterUsername, Permission.BAN_MEMBERS);
    String target = new Username(command.memberUsername()).value();

    if (actor.equals(target)) {
      throw new ServerAccessDeniedException("A member cannot ban themselves");
    }

    if (server.ownerUsername().equals(target)) {
      throw new OwnerCannotBeRemovedFromServerException(
          "The server owner cannot be banned from the server");
    }

    if (bans.existsByServerIdAndUsername(server.serverId(), target)) {
      throw new MemberAlreadyBannedException(
          "User " + target + " is already banned from server " + server.serverId());
    }

    if (!members.existsByServerIdAndUsername(server.serverId(), target)) {
      throw new MemberNotFoundException(
          "User " + target + " is not a member of server " + server.serverId());
    }

    // CA2: jerarquía — no se puede banear a quien tiene un rol igual o superior.
    // Va después de confirmar la membresía para que un no-miembro siga dando 404.
    hierarchyChecker.ensureCanModerate(server, actor, target);

    members.delete(server.serverId(), target);
    bans.save(ServerBan.of(server.serverId(), target, actor, clock.instant(), command.reason()));
    audit.log(
        ModerationAuditEntry.of(
            server.serverId(),
            actor,
            ModerationAction.BAN,
            target,
            clock.instant(),
            command.reason(),
            command.reportId()));
    notifier.userChanged(server.serverId(), target, AuthorizationChangeReason.MEMBER_BANNED);
  }
}
