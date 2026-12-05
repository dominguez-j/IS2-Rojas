package com.discordia.server.application.usecase.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.member.MuteMemberCommand;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.service.AuthorizationChangeNotifier;
import com.discordia.server.application.usecase.authorization.MemberHierarchyChecker;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.member.MemberNotFoundException;
import com.discordia.server.domain.exception.member.OwnerCannotBeRemovedFromServerException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.RolePermission;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerMute;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MuteMemberServiceTest {

  private ServerRepositoryPort servers;
  private ServerMemberRepositoryPort members;
  private ServerMuteRepositoryPort mutes;
  private MemberRoleRepositoryPort memberRoles;
  private RolePermissionRepositoryPort rolePermissions;
  private RoleRepositoryPort roles;
  private ModerationAuditLoggerPort audit;
  private MuteMemberService service;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000500");
  private static final String OWNER = "mateo";
  private static final String TARGET = "lucia";
  private static final Long ROLE_ID = 7L;
  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");

  @BeforeEach
  void setUp() {
    servers = mock(ServerRepositoryPort.class);
    members = mock(ServerMemberRepositoryPort.class);
    mutes = mock(ServerMuteRepositoryPort.class);
    memberRoles = mock(MemberRoleRepositoryPort.class);
    rolePermissions = mock(RolePermissionRepositoryPort.class);
    roles = mock(RoleRepositoryPort.class);
    audit = mock(ModerationAuditLoggerPort.class);
    service =
        new MuteMemberService(
            servers,
            members,
            mutes,
            new ServerPermissionVerifier(
                members, memberRoles, rolePermissions, mutes, servers, Clock.systemUTC()),
            new MemberHierarchyChecker(memberRoles, roles),
            audit,
            mock(AuthorizationChangeNotifier.class),
            Clock.fixed(NOW, ZoneOffset.UTC));
    when(servers.findById(SERVER_ID)).thenReturn(Optional.of(server()));
  }

  @Test
  void shouldRecordTheMuteWithTheExpiryWhenTheOwnerMutes() {
    when(members.existsByServerIdAndUsername(SERVER_ID, TARGET)).thenReturn(true);
    when(mutes.save(any(ServerMute.class))).thenAnswer(invocation -> invocation.getArgument(0));

    ServerMute result = service.execute(new MuteMemberCommand(SERVER_ID, TARGET, 600), OWNER);

    assertThat(result.username()).isEqualTo(TARGET);
    assertThat(result.mutedBy()).isEqualTo(OWNER);
    assertThat(result.mutedAt()).isEqualTo(NOW);
    assertThat(result.mutedUntil()).isEqualTo(NOW.plusSeconds(600));
    verify(audit)
        .log(ModerationAuditEntry.of(SERVER_ID, OWNER, ModerationAction.MUTE, TARGET, NOW));
  }

  @Test
  void shouldRejectMutingOneself() {
    assertThatThrownBy(() -> service.execute(new MuteMemberCommand(SERVER_ID, OWNER, 600), OWNER))
        .isInstanceOf(ServerAccessDeniedException.class)
        .hasMessage("A member cannot mute themselves");
    verify(mutes, never()).save(any(ServerMute.class));
  }

  @Test
  void shouldRejectMutingTheOwner() {
    grant("ana", Permission.MUTE_MEMBERS);

    assertThatThrownBy(() -> service.execute(new MuteMemberCommand(SERVER_ID, OWNER, 600), "ana"))
        .isInstanceOf(OwnerCannotBeRemovedFromServerException.class)
        .hasMessage("The server owner cannot be muted from the server");
    verify(mutes, never()).save(any(ServerMute.class));
  }

  @Test
  void shouldRejectMutingANonMember() {
    when(members.existsByServerIdAndUsername(SERVER_ID, TARGET)).thenReturn(false);

    assertThatThrownBy(() -> service.execute(new MuteMemberCommand(SERVER_ID, TARGET, 600), OWNER))
        .isInstanceOf(MemberNotFoundException.class);
    verify(mutes, never()).save(any(ServerMute.class));
  }

  private void grant(String username, Permission... permissions) {
    when(members.existsByServerIdAndUsername(SERVER_ID, username)).thenReturn(true);
    when(memberRoles.findByServerIdAndMemberUsernameAndDeletedAtIsNull(SERVER_ID, username))
        .thenReturn(List.of(MemberRole.assign(SERVER_ID, username, ROLE_ID, username)));
    when(rolePermissions.findByRoleIdIn(List.of(ROLE_ID)))
        .thenReturn(
            Arrays.stream(permissions)
                .map(permission -> RolePermission.grant(ROLE_ID, permission, OWNER))
                .toList());
  }

  private Server server() {
    return new Server(SERVER_ID, "server", null, OWNER, null, NOW, OWNER, NOW, OWNER, null, null);
  }
}
