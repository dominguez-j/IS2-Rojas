package com.discordia.server.application.usecase.member;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.member.UnbanMemberCommand;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerBanRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.member.BanNotFoundException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.RolePermission;
import com.discordia.server.domain.model.Server;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class UnbanMemberServiceTest {

  private ServerRepositoryPort servers;
  private ServerBanRepositoryPort bans;
  private ServerMemberRepositoryPort members;
  private MemberRoleRepositoryPort memberRoles;
  private RolePermissionRepositoryPort rolePermissions;
  private RoleRepositoryPort roleRepositoryPort;
  private ModerationAuditLoggerPort audit;
  private UnbanMemberService service;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000600");
  private static final String OWNER = "mateo";
  private static final String TARGET = "lucia";
  private static final String MODERATOR = "ana";
  private static final Long ROLE_ID = 7L;
  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");

  @BeforeEach
  void setUp() {
    servers = mock(ServerRepositoryPort.class);
    bans = mock(ServerBanRepositoryPort.class);
    members = mock(ServerMemberRepositoryPort.class);
    memberRoles = mock(MemberRoleRepositoryPort.class);
    rolePermissions = mock(RolePermissionRepositoryPort.class);
    roleRepositoryPort = org.mockito.Mockito.mock(RoleRepositoryPort.class);
    audit = mock(ModerationAuditLoggerPort.class);
    service =
        new UnbanMemberService(
            servers,
            bans,
            new ServerPermissionVerifier(
                members,
                memberRoles,
                rolePermissions,
                org.mockito.Mockito.mock(ServerMuteRepositoryPort.class),
                servers,
                Clock.systemUTC()),
            audit,
            Clock.fixed(NOW, ZoneOffset.UTC));
    when(servers.findById(SERVER_ID)).thenReturn(Optional.of(server()));
  }

  @Test
  void shouldRemoveTheBanWhenTheOwnerUnbans() {
    when(bans.existsByServerIdAndUsername(SERVER_ID, TARGET)).thenReturn(true);

    service.execute(new UnbanMemberCommand(SERVER_ID, TARGET), OWNER);

    verify(bans).delete(SERVER_ID, TARGET);
    verify(audit)
        .log(ModerationAuditEntry.of(SERVER_ID, OWNER, ModerationAction.UNBAN, TARGET, NOW));
  }

  @Test
  void shouldAllowAMemberWithTheBanPermission() {
    grant(MODERATOR, Permission.BAN_MEMBERS);
    when(bans.existsByServerIdAndUsername(SERVER_ID, TARGET)).thenReturn(true);

    service.execute(new UnbanMemberCommand(SERVER_ID, TARGET), MODERATOR);

    verify(bans).delete(SERVER_ID, TARGET);
  }

  @Test
  void shouldRejectAMemberWithoutTheBanPermission() {
    grant(MODERATOR, Permission.KICK_MEMBERS);

    assertThatThrownBy(() -> service.execute(new UnbanMemberCommand(SERVER_ID, TARGET), MODERATOR))
        .isInstanceOf(ServerAccessDeniedException.class)
        .hasMessage(
            "User " + MODERATOR + " lacks the 'ban_members' permission in server " + SERVER_ID);

    verify(bans, never()).delete(SERVER_ID, TARGET);
  }

  @Test
  void shouldThrowNotFoundWhenTheUserIsNotBanned() {
    when(bans.existsByServerIdAndUsername(SERVER_ID, TARGET)).thenReturn(false);

    assertThatThrownBy(() -> service.execute(new UnbanMemberCommand(SERVER_ID, TARGET), OWNER))
        .isInstanceOf(BanNotFoundException.class)
        .hasMessage("User " + TARGET + " is not banned from server " + SERVER_ID);

    verify(bans, never()).delete(SERVER_ID, TARGET);
  }

  @Test
  void shouldThrowNotFoundWhenTheServerDoesNotExist() {
    when(servers.findById(SERVER_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.execute(new UnbanMemberCommand(SERVER_ID, TARGET), OWNER))
        .isInstanceOf(ServerNotFoundException.class)
        .hasMessage("Server not found with id " + SERVER_ID);
  }

  private void grant(String username, Permission permission) {
    when(members.existsByServerIdAndUsername(SERVER_ID, username)).thenReturn(true);
    when(memberRoles.findByServerIdAndMemberUsernameAndDeletedAtIsNull(SERVER_ID, username))
        .thenReturn(List.of(MemberRole.assign(SERVER_ID, username, ROLE_ID, username)));
    when(rolePermissions.findByRoleIdIn(List.of(ROLE_ID)))
        .thenReturn(List.of(RolePermission.grant(ROLE_ID, permission, OWNER)));
  }

  private Server server() {
    Instant now = Instant.now();
    return new Server(SERVER_ID, "Dev", null, OWNER, null, now, OWNER, now, OWNER, null, null);
  }
}
