package com.discordia.server.application.usecase.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.member.ListServerBansCommand;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerBanRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.RolePermission;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerBan;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ListServerBansServiceTest {

  private ServerRepositoryPort servers;
  private ServerMemberRepositoryPort members;
  private MemberRoleRepositoryPort memberRoles;
  private RolePermissionRepositoryPort rolePermissions;
  private RoleRepositoryPort roleRepositoryPort;
  private ServerBanRepositoryPort bans;
  private ListServerBansService service;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000600");
  private static final String OWNER = "mateo";
  private static final String MODERATOR = "ana";
  private static final String BANNED = "lucia";
  private static final Long ROLE_ID = 9L;
  private static final Instant BANNED_AT = Instant.parse("2026-10-06T12:00:00Z");

  @BeforeEach
  void setUp() {
    servers = mock(ServerRepositoryPort.class);
    members = mock(ServerMemberRepositoryPort.class);
    memberRoles = mock(MemberRoleRepositoryPort.class);
    rolePermissions = mock(RolePermissionRepositoryPort.class);
    roleRepositoryPort = org.mockito.Mockito.mock(RoleRepositoryPort.class);
    bans = mock(ServerBanRepositoryPort.class);
    service =
        new ListServerBansService(
            bans,
            new ServerPermissionVerifier(
                members,
                memberRoles,
                rolePermissions,
                org.mockito.Mockito.mock(ServerMuteRepositoryPort.class),
                servers,
                Clock.systemUTC()));
    when(servers.findById(SERVER_ID)).thenReturn(Optional.of(server()));
  }

  @Test
  void shouldReturnTheBansWhenTheOwnerAsks() {
    ServerBan ban = ServerBan.of(SERVER_ID, BANNED, OWNER, BANNED_AT);
    when(bans.findByServerId(SERVER_ID)).thenReturn(List.of(ban));

    assertThat(service.execute(new ListServerBansCommand(SERVER_ID), OWNER)).containsExactly(ban);
  }

  @Test
  void shouldReturnTheBansWhenAMemberHasTheBanPermission() {
    ServerBan ban = ServerBan.of(SERVER_ID, BANNED, MODERATOR, BANNED_AT);
    grant(MODERATOR, Permission.BAN_MEMBERS);
    when(bans.findByServerId(SERVER_ID)).thenReturn(List.of(ban));

    assertThat(service.execute(new ListServerBansCommand(SERVER_ID), MODERATOR))
        .containsExactly(ban);
  }

  @Test
  void shouldRejectAMemberWithoutTheBanPermission() {
    grant(MODERATOR, Permission.KICK_MEMBERS);

    assertThatThrownBy(() -> service.execute(new ListServerBansCommand(SERVER_ID), MODERATOR))
        .isInstanceOf(ServerAccessDeniedException.class);

    verify(bans, never()).findByServerId(SERVER_ID);
  }

  @Test
  void shouldThrowNotFoundWhenTheServerDoesNotExist() {
    when(servers.findById(SERVER_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.execute(new ListServerBansCommand(SERVER_ID), OWNER))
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
