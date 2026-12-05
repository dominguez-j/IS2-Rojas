package com.discordia.server.application.usecase.member;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.member.BanMemberCommand;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerBanRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.service.AuthorizationChangeNotifier;
import com.discordia.server.application.usecase.authorization.MemberHierarchyChecker;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.member.MemberAlreadyBannedException;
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
import com.discordia.server.domain.model.ServerBan;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BanMemberServiceTest {

  private ServerRepositoryPort servers;
  private ServerMemberRepositoryPort members;
  private ServerBanRepositoryPort bans;
  private MemberRoleRepositoryPort memberRoles;
  private RolePermissionRepositoryPort rolePermissions;
  private RoleRepositoryPort roles;
  private ModerationAuditLoggerPort audit;
  private BanMemberService service;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000500");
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
    bans = mock(ServerBanRepositoryPort.class);
    memberRoles = mock(MemberRoleRepositoryPort.class);
    rolePermissions = mock(RolePermissionRepositoryPort.class);
    roles = mock(RoleRepositoryPort.class);
    audit = mock(ModerationAuditLoggerPort.class);
    service =
        new BanMemberService(
            servers,
            members,
            bans,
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
  void shouldRemoveTheMembershipAndRecordTheBanWhenTheOwnerBans() {
    when(members.existsByServerIdAndUsername(SERVER_ID, TARGET)).thenReturn(true);

    service.execute(new BanMemberCommand(SERVER_ID, TARGET), OWNER);

    verify(members).delete(SERVER_ID, TARGET);
    verify(bans).save(ServerBan.of(SERVER_ID, TARGET, OWNER, NOW));
    verify(audit).log(ModerationAuditEntry.of(SERVER_ID, OWNER, ModerationAction.BAN, TARGET, NOW));
  }

  @Test
  void shouldAllowAMemberWithTheBanPermission() {
    grant(MODERATOR, Permission.BAN_MEMBERS);
    when(members.existsByServerIdAndUsername(SERVER_ID, TARGET)).thenReturn(true);

    service.execute(new BanMemberCommand(SERVER_ID, TARGET), MODERATOR);

    verify(bans).save(ServerBan.of(SERVER_ID, TARGET, MODERATOR, NOW));
  }

  @Test
  void shouldRejectAMemberWithoutTheBanPermission() {
    grant(MODERATOR, Permission.KICK_MEMBERS);

    assertThatThrownBy(() -> service.execute(new BanMemberCommand(SERVER_ID, TARGET), MODERATOR))
        .isInstanceOf(ServerAccessDeniedException.class)
        .hasMessage(
            "User " + MODERATOR + " lacks the 'ban_members' permission in server " + SERVER_ID);

    verify(members, never()).delete(SERVER_ID, TARGET);
    verify(bans, never()).save(ServerBan.of(SERVER_ID, TARGET, MODERATOR, NOW));
  }

  @Test
  void shouldRejectBanningTheOwner() {
    grant(MODERATOR, Permission.BAN_MEMBERS);

    assertThatThrownBy(() -> service.execute(new BanMemberCommand(SERVER_ID, OWNER), MODERATOR))
        .isInstanceOf(OwnerCannotBeRemovedFromServerException.class)
        .hasMessage("The server owner cannot be banned from the server");

    verify(members, never()).delete(SERVER_ID, OWNER);
  }

  @Test
  void shouldRejectBanningOneself() {
    grant(TARGET, Permission.BAN_MEMBERS);

    assertThatThrownBy(() -> service.execute(new BanMemberCommand(SERVER_ID, TARGET), TARGET))
        .isInstanceOf(ServerAccessDeniedException.class)
        .hasMessage("A member cannot ban themselves");
  }

  @Test
  void shouldThrowConflictWhenTheUserIsAlreadyBanned() {
    when(bans.existsByServerIdAndUsername(SERVER_ID, TARGET)).thenReturn(true);

    assertThatThrownBy(() -> service.execute(new BanMemberCommand(SERVER_ID, TARGET), OWNER))
        .isInstanceOf(MemberAlreadyBannedException.class)
        .hasMessage("User " + TARGET + " is already banned from server " + SERVER_ID);

    verify(members, never()).delete(SERVER_ID, TARGET);
    verify(bans, never()).save(ServerBan.of(SERVER_ID, TARGET, OWNER, NOW));
  }

  @Test
  void shouldThrowNotFoundWhenTheTargetIsNotAMember() {
    when(members.existsByServerIdAndUsername(SERVER_ID, TARGET)).thenReturn(false);

    assertThatThrownBy(() -> service.execute(new BanMemberCommand(SERVER_ID, TARGET), OWNER))
        .isInstanceOf(MemberNotFoundException.class)
        .hasMessage("User " + TARGET + " is not a member of server " + SERVER_ID);

    verify(bans, never()).save(ServerBan.of(SERVER_ID, TARGET, OWNER, NOW));
  }

  @Test
  void shouldThrowNotFoundWhenTheServerDoesNotExist() {
    when(servers.findById(SERVER_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.execute(new BanMemberCommand(SERVER_ID, TARGET), OWNER))
        .isInstanceOf(ServerNotFoundException.class)
        .hasMessage("Server not found with id " + SERVER_ID);
  }

  @Test
  void shouldRejectBanningAMemberWithAHigherRole() {
    grant(MODERATOR, Permission.BAN_MEMBERS);
    assignRole(MODERATOR, ROLE_ID, 1);
    assignRole(TARGET, HIGH_ROLE_ID, 5);
    when(members.existsByServerIdAndUsername(SERVER_ID, TARGET)).thenReturn(true);

    assertThatThrownBy(() -> service.execute(new BanMemberCommand(SERVER_ID, TARGET), MODERATOR))
        .isInstanceOf(MemberHierarchyViolationException.class)
        .hasMessage("Cannot moderate a member with an equal or higher role in the hierarchy");

    verify(members, never()).delete(SERVER_ID, TARGET);
    verify(bans, never()).save(ServerBan.of(SERVER_ID, TARGET, MODERATOR, NOW));
  }

  @Test
  void shouldRejectBanningAMemberWithAnEqualRole() {
    grant(MODERATOR, Permission.BAN_MEMBERS);
    assignRole(MODERATOR, ROLE_ID, 3);
    assignRole(TARGET, HIGH_ROLE_ID, 3);
    when(members.existsByServerIdAndUsername(SERVER_ID, TARGET)).thenReturn(true);

    assertThatThrownBy(() -> service.execute(new BanMemberCommand(SERVER_ID, TARGET), MODERATOR))
        .isInstanceOf(MemberHierarchyViolationException.class)
        .hasMessage("Cannot moderate a member with an equal or higher role in the hierarchy");

    verify(members, never()).delete(SERVER_ID, TARGET);
    verify(bans, never()).save(ServerBan.of(SERVER_ID, TARGET, MODERATOR, NOW));
  }

  @Test
  void shouldAllowBanningAMemberWithALowerRole() {
    grant(MODERATOR, Permission.BAN_MEMBERS);
    assignRole(MODERATOR, ROLE_ID, 5);
    assignRole(TARGET, HIGH_ROLE_ID, 1);
    when(members.existsByServerIdAndUsername(SERVER_ID, TARGET)).thenReturn(true);

    service.execute(new BanMemberCommand(SERVER_ID, TARGET), MODERATOR);

    verify(bans).save(ServerBan.of(SERVER_ID, TARGET, MODERATOR, NOW));
  }

  @Test
  void shouldAllowTheOwnerToBanRegardlessOfHierarchy() {
    // El propietario no tiene roles asignados, pero siempre puede moderar.
    when(members.existsByServerIdAndUsername(SERVER_ID, TARGET)).thenReturn(true);

    service.execute(new BanMemberCommand(SERVER_ID, TARGET), OWNER);

    verify(bans).save(ServerBan.of(SERVER_ID, TARGET, OWNER, NOW));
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
