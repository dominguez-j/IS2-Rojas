package com.discordia.server.application.usecase.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.discordia.server.application.command.member.JoinServerByInvitationCommand;
import com.discordia.server.application.port.out.InvitationTokenHasher;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerBanRepositoryPort;
import com.discordia.server.application.port.out.ServerInvitationRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.service.AuthorizationChangeNotifier;
import com.discordia.server.domain.exception.member.MemberBannedFromServerException;
import com.discordia.server.domain.exception.server.InvitationUnavailableException;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Role;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerInvitation;
import com.discordia.server.domain.model.ServerMember;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class JoinServerByInvitationServiceTest {
  private final ServerInvitationRepositoryPort invitations =
      mock(ServerInvitationRepositoryPort.class);
  private final ServerMemberRepositoryPort members = mock(ServerMemberRepositoryPort.class);
  private final MemberRoleRepositoryPort memberRoles = mock(MemberRoleRepositoryPort.class);
  private final RoleRepositoryPort roles = mock(RoleRepositoryPort.class);
  private final ServerRepositoryPort servers = mock(ServerRepositoryPort.class);
  private final ServerBanRepositoryPort bans = mock(ServerBanRepositoryPort.class);
  private final InvitationTokenHasher hasher = mock(InvitationTokenHasher.class);
  private final ModerationAuditLoggerPort audit = mock(ModerationAuditLoggerPort.class);
  private final UUID serverId = UUID.randomUUID();
  private final Instant now = Instant.parse("2026-10-02T12:00:00Z");
  private final Role everyoneRole =
      new Role(
          1L,
          serverId,
          Role.EVERYONE_NAME,
          "#99AAB5",
          Role.EVERYONE_POSITION,
          now,
          "owner",
          now,
          "owner",
          null,
          null);
  private JoinServerByInvitationService service;

  @BeforeEach
  void setUp() {
    service =
        new JoinServerByInvitationService(
            invitations,
            members,
            memberRoles,
            roles,
            servers,
            bans,
            hasher,
            Clock.fixed(now, ZoneOffset.UTC),
            audit,
            mock(AuthorizationChangeNotifier.class));
    when(hasher.hash("token")).thenReturn("hash");
    when(roles.findByServerId(serverId)).thenReturn(List.of(everyoneRole));
    when(memberRoles.save(any(MemberRole.class))).thenAnswer(call -> call.getArgument(0));
    when(servers.findById(serverId)).thenReturn(Optional.of(activeServer()));
  }

  @Test
  void joinsUsingUsernameAndConsumesOneInvitationUse() {
    var invitation = invitation(now.plusSeconds(60));
    when(invitations.findByTokenHashForUpdate("hash")).thenReturn(Optional.of(invitation));
    when(members.save(any())).thenAnswer(call -> call.getArgument(0));

    var joined = service.execute(new JoinServerByInvitationCommand("token", "mateo"));

    assertThat(joined.member()).isEqualTo(new ServerMember(serverId, "mateo", now));
    assertThat(joined.roles()).containsExactly(Role.EVERYONE_NAME);
    verify(members).existsByServerIdAndUsername(serverId, "mateo");
    verify(invitations).save(invitation.registerUse());

    org.mockito.ArgumentCaptor<ModerationAuditEntry> auditCaptor =
        org.mockito.ArgumentCaptor.forClass(ModerationAuditEntry.class);
    verify(audit).log(auditCaptor.capture());
    ModerationAuditEntry entry = auditCaptor.getValue();
    assertThat(entry.serverId()).isEqualTo(serverId);
    assertThat(entry.actor()).isEqualTo("mateo");
    assertThat(entry.action()).isEqualTo(ModerationAction.INVITATION_USED);
    assertThat(entry.createdAt()).isEqualTo(now);
  }

  @Test
  void deletedServerDoesNotAllowJoinEvenWithAValidInvitation() {
    when(servers.findById(serverId)).thenReturn(Optional.empty());
    when(invitations.findByTokenHashForUpdate("hash"))
        .thenReturn(Optional.of(invitation(now.plusSeconds(60))));

    assertThatThrownBy(() -> service.execute(new JoinServerByInvitationCommand("token", "mateo")))
        .isInstanceOf(InvitationUnavailableException.class);
    verifyNoInteractions(members);
    verify(invitations, never()).save(any());
  }

  @Test
  void repeatedJoinDoesNotDuplicateMembershipOrConsumeAnotherUse() {
    when(invitations.findByTokenHashForUpdate("hash")).thenReturn(Optional.of(invitation(null)));
    var member = new ServerMember(serverId, "mateo", now.minusSeconds(10));
    when(members.existsByServerIdAndUsername(serverId, "mateo")).thenReturn(true);
    when(members.findByServerIdAndUsername(serverId, "mateo")).thenReturn(Optional.of(member));
    when(memberRoles.findByServerIdAndMemberUsernameAndDeletedAtIsNull(serverId, "mateo"))
        .thenReturn(List.of(MemberRole.assign(serverId, "mateo", everyoneRole.roleId(), "mateo")));
    when(roles.findById(everyoneRole.roleId())).thenReturn(Optional.of(everyoneRole));

    var joined = service.execute(new JoinServerByInvitationCommand("token", "mateo"));

    assertThat(joined.member()).isEqualTo(member);
    assertThat(joined.roles()).containsExactly(Role.EVERYONE_NAME);
    verify(members, never()).save(any());
    verify(invitations, never()).save(any());
    verify(audit, never()).log(any(com.discordia.server.domain.model.ModerationAuditEntry.class));
  }

  @Test
  void joinsAssignsEveryonePlusConfiguredDefaultRole() {
    var defaultRole =
        new Role(2L, serverId, "Moderador", "#99AAB5", 1, now, "owner", now, "owner", null, null);
    var server =
        new Server(serverId, "Servidor", null, "owner", 2L, now, "owner", now, "owner", null, null);
    when(servers.findById(serverId)).thenReturn(Optional.of(server));
    when(roles.findById(2L)).thenReturn(Optional.of(defaultRole));
    var invitation = invitation(now.plusSeconds(60));
    when(invitations.findByTokenHashForUpdate("hash")).thenReturn(Optional.of(invitation));
    when(members.save(any())).thenAnswer(call -> call.getArgument(0));

    var joined = service.execute(new JoinServerByInvitationCommand("token", "mateo"));

    assertThat(joined.roles()).containsExactly(Role.EVERYONE_NAME, "Moderador");
    verify(memberRoles, times(2)).save(any(MemberRole.class));
  }

  @Test
  void joinsAssignsEveryoneOnlyOnceWhenItIsTheConfiguredDefaultRole() {
    // @everyone es el rol por defecto de fábrica, así que es el camino habitual: no se asigna dos
    // veces, porque la clave primaria (servidor, miembro, rol) rechazaría el segundo insert.
    var server =
        new Server(
            serverId,
            "Servidor",
            null,
            "owner",
            everyoneRole.roleId(),
            now,
            "owner",
            now,
            "owner",
            null,
            null);
    when(servers.findById(serverId)).thenReturn(Optional.of(server));
    when(roles.findById(everyoneRole.roleId())).thenReturn(Optional.of(everyoneRole));
    var invitation = invitation(now.plusSeconds(60));
    when(invitations.findByTokenHashForUpdate("hash")).thenReturn(Optional.of(invitation));
    when(members.save(any())).thenAnswer(call -> call.getArgument(0));

    var joined = service.execute(new JoinServerByInvitationCommand("token", "mateo"));

    assertThat(joined.roles()).containsExactly(Role.EVERYONE_NAME);
    verify(memberRoles, times(1)).save(any(MemberRole.class));
  }

  @Test
  void expiredInvitationDoesNotCreateMembership() {
    when(invitations.findByTokenHashForUpdate("hash")).thenReturn(Optional.of(invitation(now)));

    assertThatThrownBy(() -> service.execute(new JoinServerByInvitationCommand("token", "mateo")))
        .isInstanceOf(InvitationUnavailableException.class);
    verifyNoInteractions(members);
    verify(invitations, never()).save(any());
  }

  @Test
  void bannedUserCannotJoinEvenWithAValidInvitation() {
    when(invitations.findByTokenHashForUpdate("hash")).thenReturn(Optional.of(invitation(null)));
    when(bans.existsByServerIdAndUsername(serverId, "mateo")).thenReturn(true);

    assertThatThrownBy(() -> service.execute(new JoinServerByInvitationCommand("token", "mateo")))
        .isInstanceOf(MemberBannedFromServerException.class)
        .hasMessage("User mateo is banned from server " + serverId);

    verifyNoInteractions(members);
    verify(invitations, never()).save(any());
  }

  private Server activeServer() {
    return new Server(
        serverId, "Servidor", null, "owner", null, now, "owner", now, "owner", null, null);
  }

  private ServerInvitation invitation(Instant expiresAt) {
    return new ServerInvitation(
        UUID.randomUUID(), serverId, "hash", "owner", now, expiresAt, 5, 0, null);
  }
}
