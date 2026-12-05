package com.discordia.server.application.usecase.member;

import com.discordia.server.application.command.member.JoinServerByInvitationCommand;
import com.discordia.server.application.event.AuthorizationChangeReason;
import com.discordia.server.application.port.in.member.JoinServerByInvitationUseCase;
import com.discordia.server.application.port.out.InvitationTokenHasher;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerBanRepositoryPort;
import com.discordia.server.application.port.out.ServerInvitationRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.member.JoinedServerMember;
import com.discordia.server.application.service.AuthorizationChangeNotifier;
import com.discordia.server.domain.exception.member.MemberBannedFromServerException;
import com.discordia.server.domain.exception.server.InvitationUnavailableException;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Role;
import com.discordia.server.domain.model.ServerInvitation;
import com.discordia.server.domain.model.ServerMember;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class JoinServerByInvitationService implements JoinServerByInvitationUseCase {
  private final ServerInvitationRepositoryPort invitations;
  private final ServerMemberRepositoryPort members;
  private final MemberRoleRepositoryPort memberRoles;
  private final RoleRepositoryPort roles;
  private final ServerRepositoryPort serverRepositoryPort;
  private final ServerBanRepositoryPort bans;
  private final InvitationTokenHasher tokenHasher;
  private final Clock clock;
  private final ModerationAuditLoggerPort audit;
  private final AuthorizationChangeNotifier notifier;

  public JoinServerByInvitationService(
      ServerInvitationRepositoryPort invitations,
      ServerMemberRepositoryPort members,
      MemberRoleRepositoryPort memberRoles,
      RoleRepositoryPort roles,
      ServerRepositoryPort serverRepositoryPort,
      ServerBanRepositoryPort bans,
      InvitationTokenHasher tokenHasher,
      Clock clock,
      ModerationAuditLoggerPort audit,
      AuthorizationChangeNotifier notifier) {
    this.invitations = invitations;
    this.members = members;
    this.memberRoles = memberRoles;
    this.roles = roles;
    this.serverRepositoryPort = serverRepositoryPort;
    this.bans = bans;
    this.tokenHasher = tokenHasher;
    this.clock = clock;
    this.audit = audit;
    this.notifier = notifier;
  }

  @Override
  @Transactional
  public JoinedServerMember execute(JoinServerByInvitationCommand command) {
    Instant now = clock.instant();
    ServerInvitation invitation =
        invitations
            .findByTokenHashForUpdate(tokenHasher.hash(command.token()))
            .filter(candidate -> candidate.isUsableAt(now))
            .orElseThrow(InvitationUnavailableException::new);

    UUID serverId = invitation.serverId();
    // Un servidor dado de baja no acepta membresías nuevas aunque la invitación siga vigente.
    serverRepositoryPort.findById(serverId).orElseThrow(InvitationUnavailableException::new);

    // Un ban quitó la membresía y dejó este registro: el token de invitación no lo habilita a
    // volver, así que se compueba antes de crear la membresía y sin consumir la invitación.
    if (bans.existsByServerIdAndUsername(serverId, command.username())) {
      throw new MemberBannedFromServerException(
          "User " + command.username() + " is banned from server " + serverId);
    }
    if (members.existsByServerIdAndUsername(serverId, command.username())) {
      ServerMember alreadyMember =
          members.findByServerIdAndUsername(serverId, command.username()).orElseThrow();
      return new JoinedServerMember(alreadyMember, activeRoleNames(serverId, command.username()));
    }

    ServerMember membership = new ServerMember(serverId, command.username(), now);
    ServerMember saved = members.save(membership);
    List<Role> assignedRoles = assignDefaultRoles(serverId, command.username());
    invitations.save(invitation.registerUse());

    // Audit log: uso de invitación (solo cuando se crea la membresía, no si ya era miembro).
    audit.log(
        ModerationAuditEntry.forInvitationAction(
            serverId, command.username(), ModerationAction.INVITATION_USED, now));

    notifier.userChanged(serverId, saved.username(), AuthorizationChangeReason.MEMBER_JOINED);
    return new JoinedServerMember(saved, assignedRoles.stream().map(Role::name).toList());
  }

  /** Nombres de los roles vigentes asignados al miembro, en el mismo orden de asignación. */
  private List<String> activeRoleNames(UUID serverId, String username) {
    List<String> names = new ArrayList<>();
    for (MemberRole assignment :
        memberRoles.findByServerIdAndMemberUsernameAndDeletedAtIsNull(serverId, username)) {
      roles
          .findById(assignment.roleId())
          .filter(role -> role.deletedAt() == null)
          .ifPresent(role -> names.add(role.name()));
    }
    return names;
  }

  /**
   * Asigna el rol por defecto del servidor, que es {@code @everyone} salvo que el propietario haya
   * configurado un rol extra. Cuando el por defecto es el propio {@code @everyone} no se asigna dos
   * veces: el miembro ya lo recibió más arriba y la clave primaria (servidor, miembro, rol)
   * rechazaría el segundo insert.
   */
  private List<Role> assignDefaultRoles(UUID serverId, String username) {
    List<Role> serverRoles = roles.findByServerId(serverId);
    Role everyoneRole =
        serverRoles.stream()
            .filter(Role::isEveryoneRole)
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("Server missing @everyone role"));
    memberRoles.save(MemberRole.assign(serverId, username, everyoneRole.roleId(), username));

    List<Role> assigned = new ArrayList<>();
    assigned.add(everyoneRole);

    var serverOpt = serverRepositoryPort.findById(serverId);
    if (serverOpt.isPresent() && serverOpt.get().defaultRoleId() != null) {
      Role defaultRole =
          serverOpt
              .flatMap(server -> roles.findById(server.defaultRoleId()))
              .filter(r -> r.deletedAt() == null && r.serverId().equals(serverId))
              .orElse(null);
      if (defaultRole != null && !defaultRole.roleId().equals(everyoneRole.roleId())) {
        memberRoles.save(MemberRole.assign(serverId, username, defaultRole.roleId(), username));
        assigned.add(defaultRole);
      }
    }
    return assigned;
  }
}
