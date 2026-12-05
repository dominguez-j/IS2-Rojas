package com.discordia.server.application.usecase.member;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.member.KickMemberCommand;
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
import com.discordia.server.domain.exception.member.MemberHierarchyViolationException;
import com.discordia.server.domain.exception.member.MemberNotFoundException;
import com.discordia.server.domain.exception.member.OwnerCannotBeRemovedFromServerException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Role;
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

class KickMemberServiceTest {

  private ServerRepositoryPort servers;
  private ServerMemberRepositoryPort members;
  private MemberRoleRepositoryPort memberRoles;
  private RolePermissionRepositoryPort rolePermissions;
  private RoleRepositoryPort roles;
  private ModerationAuditLoggerPort audit;
  private KickMemberService service;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000400");
  private static final String OWNER = "mateo";
  private static final String TARGET = "lucia";
  private static final String MODERATOR = "ana";
  private static final Long ROLE_ID = 7L;
  private static final Long HIGH_ROLE_ID = 8L;
  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");

  @BeforeEach
  void setUp() {
    servers = mock(ServerRepositoryPort.class);
    members = mock(ServerMemberRepositoryPort.class);
    memberRoles = mock(MemberRoleRepositoryPort.class);
    rolePermissions = mock(RolePermissionRepositoryPort.class);
    roles = mock(RoleRepositoryPort.class);
    audit = mock(ModerationAuditLoggerPort.class);
    service =
        new KickMemberService(
            servers,
            members,
            new ServerPermissionVerifier(
                members,
                memberRoles,
                rolePermissions,
                org.mockito.Mockito.mock(ServerMuteRepositoryPort.class),
                servers,
                Clock.systemUTC()),
            new MemberHierarchyChecker(memberRoles, roles),
            audit,
            mock(AuthorizationChangeNotifier.class),
            Clock.fixed(NOW, ZoneOffset.UTC));
    when(servers.findById(SERVER_ID)).thenReturn(Optional.of(server()));
  }

  @Test
  void shouldRemoveTheMembershipWhenTheOwnerKicks() {
    when(members.existsByServerIdAndUsername(SERVER_ID, TARGET)).thenReturn(true);

    service.execute(new KickMemberCommand(SERVER_ID, TARGET), OWNER);

    verify(members).delete(SERVER_ID, TARGET);
    verify(audit)
        .log(ModerationAuditEntry.of(SERVER_ID, OWNER, ModerationAction.KICK, TARGET, NOW));
  }

  @Test
  void shouldAllowAMemberWithTheKickPermission() {
    grant(MODERATOR, Permission.KICK_MEMBERS);
    when(members.existsByServerIdAndUsername(SERVER_ID, TARGET)).thenReturn(true);

    service.execute(new KickMemberCommand(SERVER_ID, TARGET), MODERATOR);

    verify(members).delete(SERVER_ID, TARGET);
  }

  @Test
  void shouldRejectAMemberWithoutTheKickPermission() {
    grant(TARGET, Permission.VIEW_CHANNELS);

    assertThatThrownBy(() -> service.execute(new KickMemberCommand(SERVER_ID, OWNER), TARGET))
        .isInstanceOf(ServerAccessDeniedException.class)
        .hasMessage(
            "User " + TARGET + " lacks the 'kick_members' permission in server " + SERVER_ID);

    verify(members, never()).delete(SERVER_ID, OWNER);
  }

  @Test
  void shouldRejectANonMemberRequester() {
    assertThatThrownBy(() -> service.execute(new KickMemberCommand(SERVER_ID, TARGET), TARGET))
        .isInstanceOf(ServerAccessDeniedException.class)
        .hasMessage("Only members of server " + SERVER_ID + " can perform this action");
  }

  @Test
  void shouldRejectKickingTheOwner() {
    grant(MODERATOR, Permission.KICK_MEMBERS);

    assertThatThrownBy(() -> service.execute(new KickMemberCommand(SERVER_ID, OWNER), MODERATOR))
        .isInstanceOf(OwnerCannotBeRemovedFromServerException.class)
        .hasMessage("The server owner cannot be kicked from the server");

    verify(members, never()).delete(SERVER_ID, OWNER);
  }

  @Test
  void shouldRejectKickingOneself() {
    grant(TARGET, Permission.KICK_MEMBERS);

    assertThatThrownBy(() -> service.execute(new KickMemberCommand(SERVER_ID, TARGET), TARGET))
        .isInstanceOf(ServerAccessDeniedException.class)
        .hasMessage("A member cannot kick themselves; leave the server instead");
  }

  @Test
  void shouldRejectTheOwnerKickingThemselves() {
    assertThatThrownBy(() -> service.execute(new KickMemberCommand(SERVER_ID, OWNER), OWNER))
        .isInstanceOf(ServerAccessDeniedException.class)
        .hasMessage("A member cannot kick themselves; leave the server instead");
  }

  @Test
  void shouldThrowNotFoundWhenTheTargetIsNotAMember() {
    when(members.existsByServerIdAndUsername(SERVER_ID, TARGET)).thenReturn(false);

    assertThatThrownBy(() -> service.execute(new KickMemberCommand(SERVER_ID, TARGET), OWNER))
        .isInstanceOf(MemberNotFoundException.class)
        .hasMessage("User " + TARGET + " is not a member of server " + SERVER_ID);

    verify(members, never()).delete(SERVER_ID, TARGET);
  }

  @Test
  void shouldThrowNotFoundWhenTheServerDoesNotExist() {
    when(servers.findById(SERVER_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.execute(new KickMemberCommand(SERVER_ID, TARGET), OWNER))
        .isInstanceOf(ServerNotFoundException.class)
        .hasMessage("Server not found with id " + SERVER_ID);
  }

  @Test
  void shouldRejectKickingAMemberWithAHigherRole() {
    grant(MODERATOR, Permission.KICK_MEMBERS);
    assignRole(MODERATOR, ROLE_ID, 1);
    assignRole(TARGET, HIGH_ROLE_ID, 5);
    when(members.existsByServerIdAndUsername(SERVER_ID, TARGET)).thenReturn(true);

    assertThatThrownBy(() -> service.execute(new KickMemberCommand(SERVER_ID, TARGET), MODERATOR))
        .isInstanceOf(MemberHierarchyViolationException.class)
        .hasMessage("Cannot moderate a member with an equal or higher role in the hierarchy");

    verify(members, never()).delete(SERVER_ID, TARGET);
  }

  @Test
  void shouldRejectKickingAMemberWithAnEqualRole() {
    grant(MODERATOR, Permission.KICK_MEMBERS);
    assignRole(MODERATOR, ROLE_ID, 3);
    assignRole(TARGET, HIGH_ROLE_ID, 3);
    when(members.existsByServerIdAndUsername(SERVER_ID, TARGET)).thenReturn(true);

    assertThatThrownBy(() -> service.execute(new KickMemberCommand(SERVER_ID, TARGET), MODERATOR))
        .isInstanceOf(MemberHierarchyViolationException.class)
        .hasMessage("Cannot moderate a member with an equal or higher role in the hierarchy");

    verify(members, never()).delete(SERVER_ID, TARGET);
  }

  @Test
  void shouldAllowKickingAMemberWithALowerRole() {
    grant(MODERATOR, Permission.KICK_MEMBERS);
    assignRole(MODERATOR, ROLE_ID, 5);
    assignRole(TARGET, HIGH_ROLE_ID, 1);
    when(members.existsByServerIdAndUsername(SERVER_ID, TARGET)).thenReturn(true);

    service.execute(new KickMemberCommand(SERVER_ID, TARGET), MODERATOR);

    verify(members).delete(SERVER_ID, TARGET);
  }

  @Test
  void shouldAllowTheOwnerToKickRegardlessOfHierarchy() {
    // El propietario no tiene roles asignados, pero siempre puede moderar.
    when(members.existsByServerIdAndUsername(SERVER_ID, TARGET)).thenReturn(true);

    service.execute(new KickMemberCommand(SERVER_ID, TARGET), OWNER);

    verify(members).delete(SERVER_ID, TARGET);
  }

  private void grant(String username, Permission permission) {
    when(members.existsByServerIdAndUsername(SERVER_ID, username)).thenReturn(true);
    when(memberRoles.findByServerIdAndMemberUsernameAndDeletedAtIsNull(SERVER_ID, username))
        .thenReturn(List.of(MemberRole.assign(SERVER_ID, username, ROLE_ID, username)));
    when(rolePermissions.findByRoleIdIn(List.of(ROLE_ID)))
        .thenReturn(List.of(RolePermission.grant(ROLE_ID, permission, OWNER)));
    // Rol propio por encima de @everyone: quien lo tiene modera a los que solo
    // tienen el rol por defecto.
    when(roles.findById(ROLE_ID))
        .thenReturn(Optional.of(Role.create(SERVER_ID, "moderator", "#FF0000", 1, OWNER)));
  }

  /** Asigna un rol con la posición indicada al miembro (para tests de jerarquía). */
  private void assignRole(String username, Long roleId, int position) {
    when(memberRoles.findByServerIdAndMemberUsernameAndDeletedAtIsNull(SERVER_ID, username))
        .thenReturn(List.of(MemberRole.assign(SERVER_ID, username, roleId, username)));
    when(roles.findById(roleId))
        .thenReturn(
            Optional.of(Role.create(SERVER_ID, "role-" + roleId, "#FF0000", position, OWNER)));
  }

  private Server server() {
    Instant now = Instant.now();
    return new Server(SERVER_ID, "Dev", null, OWNER, null, now, OWNER, now, OWNER, null, null);
  }
}
