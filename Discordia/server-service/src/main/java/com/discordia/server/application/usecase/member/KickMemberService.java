package com.discordia.server.application.usecase.member;

import com.discordia.server.application.command.member.KickMemberCommand;
import com.discordia.server.application.event.AuthorizationChangeReason;
import com.discordia.server.application.port.in.member.KickMemberUseCase;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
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
import com.discordia.server.domain.model.Username;
import java.time.Clock;
import org.springframework.stereotype.Service;

/**
 * Expulsa a un miembro del servidor: quita su membresía y sus roles, sin impedir volver a entrar.
 * Para bloquear el reingreso está {@link BanMemberService}.
 */
@Service
public class KickMemberService implements KickMemberUseCase {

  private final ServerRepositoryPort servers;
  private final ServerMemberRepositoryPort members;
  private final ServerPermissionVerifier permissionVerifier;
  private final MemberHierarchyChecker hierarchyChecker;
  private final ModerationAuditLoggerPort audit;
  private final AuthorizationChangeNotifier notifier;
  private final Clock clock;

  public KickMemberService(
      ServerRepositoryPort servers,
      ServerMemberRepositoryPort members,
      ServerPermissionVerifier permissionVerifier,
      MemberHierarchyChecker hierarchyChecker,
      ModerationAuditLoggerPort audit,
      AuthorizationChangeNotifier notifier,
      Clock clock) {
    this.servers = servers;
    this.members = members;
    this.permissionVerifier = permissionVerifier;
    this.hierarchyChecker = hierarchyChecker;
    this.audit = audit;
    this.notifier = notifier;
    this.clock = clock;
  }

  @Override
  public void execute(KickMemberCommand command, String requesterUsername) {
    Server server =
        servers
            .findById(command.serverId())
            .orElseThrow(
                () ->
                    new ServerNotFoundException("Server not found with id " + command.serverId()));

    String actor = permissionVerifier.require(server, requesterUsername, Permission.KICK_MEMBERS);
    String target = new Username(command.memberUsername()).value();

    if (actor.equals(target)) {
      throw new ServerAccessDeniedException(
          "A member cannot kick themselves; leave the server instead");
    }

    if (server.ownerUsername().equals(target)) {
      throw new OwnerCannotBeRemovedFromServerException(
          "The server owner cannot be kicked from the server");
    }

    if (!members.existsByServerIdAndUsername(server.serverId(), target)) {
      throw new MemberNotFoundException(
          "User " + target + " is not a member of server " + server.serverId());
    }

    // CA2: jerarquía — no se puede expulsar a quien tiene un rol igual o superior.
    // Va después de confirmar la membresía para que un no-miembro siga dando 404.
    hierarchyChecker.ensureCanModerate(server, actor, target);

    members.delete(server.serverId(), target);
    audit.log(
        ModerationAuditEntry.of(
            server.serverId(),
            actor,
            ModerationAction.KICK,
            target,
            clock.instant(),
            command.reason(),
            command.reportId()));
    notifier.userChanged(server.serverId(), target, AuthorizationChangeReason.MEMBER_KICKED);
  }
}
