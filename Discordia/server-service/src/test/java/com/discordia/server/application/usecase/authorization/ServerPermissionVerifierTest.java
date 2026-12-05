package com.discordia.server.application.usecase.authorization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.EffectivePermissions;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.RolePermission;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerMute;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ServerPermissionVerifierTest {

  private ServerMemberRepositoryPort members;
  private MemberRoleRepositoryPort memberRoles;
  private RolePermissionRepositoryPort rolePermissions;
  private ServerRepositoryPort servers;
  private ServerPermissionVerifier verifier;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000300");
  private static final String OWNER = "mateo";
  private static final String MEMBER = "lucia";
  private static final Long ROLE_ID = 7L;

  /** Rol alto y rol bajo del mismo actor, para comprobar la unión de sus permisos. */
  private static final Long HIGH_ROLE_ID = 12L;

  private static final Long LOW_ROLE_ID = 3L;

  @BeforeEach
  void setUp() {
    members = mock(ServerMemberRepositoryPort.class);
    memberRoles = mock(MemberRoleRepositoryPort.class);
    rolePermissions = mock(RolePermissionRepositoryPort.class);
    servers = mock(ServerRepositoryPort.class);
    verifier =
        new ServerPermissionVerifier(
            members,
            memberRoles,
            rolePermissions,
            org.mockito.Mockito.mock(ServerMuteRepositoryPort.class),
            servers,
            Clock.systemUTC());
  }

  @Test
  void shouldLoadTheServerWhenOnlyTheIdIsGiven() {
    when(servers.findById(SERVER_ID)).thenReturn(Optional.of(server()));

    String actor = verifier.require(SERVER_ID, OWNER, Permission.MANAGE_ROLES);

    assertThat(actor).isEqualTo(OWNER);
    verifyNoInteractions(members, memberRoles, rolePermissions);
  }

  @Test
  void shouldFailWithNotFoundWhenTheServerDoesNotExist() {
    when(servers.findById(SERVER_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> verifier.require(SERVER_ID, OWNER, Permission.MANAGE_ROLES))
        .isInstanceOf(ServerNotFoundException.class)
        .hasMessage("Server not found with id " + SERVER_ID);
  }

  @Test
  void shouldCheckThePermissionWhenOnlyTheIdIsGiven() {
    when(servers.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    grant(MEMBER, Permission.MANAGE_ROLES);

    String actor = verifier.require(SERVER_ID, MEMBER, Permission.MANAGE_ROLES);

    assertThat(actor).isEqualTo(MEMBER);
  }

  @Test
  void shouldAuthorizeTheOwnerWithoutLookingAtRoles() {
    String actor = verifier.require(server(), OWNER, Permission.KICK_MEMBERS);

    assertThat(actor).isEqualTo(OWNER);
    verifyNoInteractions(members, memberRoles, rolePermissions);
  }

  @Test
  void shouldAuthorizeAMemberWithTheRequiredPermission() {
    grant(MEMBER, Permission.KICK_MEMBERS);

    String actor = verifier.require(server(), MEMBER, Permission.KICK_MEMBERS);

    assertThat(actor).isEqualTo(MEMBER);
    verify(memberRoles).findByServerIdAndMemberUsernameAndDeletedAtIsNull(SERVER_ID, MEMBER);
    verify(rolePermissions).findByRoleIdIn(List.of(ROLE_ID));
  }

  @Test
  void shouldAuthorizeAnyOperationForAdministrators() {
    grant(MEMBER, Permission.VIEW_CHANNELS, Permission.ADMINISTRATOR);

    assertThat(verifier.require(server(), MEMBER, Permission.BAN_MEMBERS)).isEqualTo(MEMBER);
    assertThat(verifier.require(server(), MEMBER, Permission.KICK_MEMBERS)).isEqualTo(MEMBER);
  }

  @Test
  void shouldRejectAMemberWithoutTheRequiredPermission() {
    grant(MEMBER, Permission.VIEW_CHANNELS);

    assertThatThrownBy(() -> verifier.require(server(), MEMBER, Permission.BAN_MEMBERS))
        .isInstanceOf(ServerAccessDeniedException.class)
        .hasMessage("User lucia lacks the 'ban_members' permission in server " + SERVER_ID);
  }

  @Test
  void shouldRejectAMemberWithoutAnyRole() {
    when(members.existsByServerIdAndUsername(SERVER_ID, MEMBER)).thenReturn(true);
    when(memberRoles.findByServerIdAndMemberUsernameAndDeletedAtIsNull(SERVER_ID, MEMBER))
        .thenReturn(List.of());

    assertThatThrownBy(() -> verifier.require(server(), MEMBER, Permission.KICK_MEMBERS))
        .isInstanceOf(ServerAccessDeniedException.class);
  }

  @Test
  void shouldRejectANonMember() {
    when(members.existsByServerIdAndUsername(SERVER_ID, MEMBER)).thenReturn(false);

    assertThatThrownBy(() -> verifier.require(server(), MEMBER, Permission.KICK_MEMBERS))
        .isInstanceOf(ServerAccessDeniedException.class)
        .hasMessage("Only members of server " + SERVER_ID + " can perform this action");
  }

  @Test
  void shouldReportAdministratorForTheOwnerWithoutLookingAtRoles() {
    EffectivePermissions permissions = verifier.permissionsOf(server(), OWNER);

    assertThat(permissions.granted()).containsExactly(Permission.ADMINISTRATOR);
    assertThat(permissions.grants(Permission.SEND_MESSAGES)).isTrue();
    verifyNoInteractions(members, memberRoles, rolePermissions);
  }

  @Test
  void shouldReportTheUnionOfPermissionsForAMember() {
    grant(MEMBER, Permission.VIEW_CHANNELS, Permission.SEND_MESSAGES);

    EffectivePermissions permissions = verifier.permissionsOf(server(), MEMBER);

    assertThat(permissions.granted())
        .containsExactlyInAnyOrder(Permission.VIEW_CHANNELS, Permission.SEND_MESSAGES);
    assertThat(permissions.grants(Permission.MANAGE_MESSAGES)).isFalse();
  }

  @Test
  void shouldReportNoPermissionsForANonMember() {
    when(members.existsByServerIdAndUsername(SERVER_ID, MEMBER)).thenReturn(false);

    EffectivePermissions permissions = verifier.permissionsOf(server(), MEMBER);

    assertThat(permissions.granted()).isEmpty();
    verifyNoInteractions(memberRoles, rolePermissions);
  }

  @Test
  void shouldLoadTheServerWhenReportingPermissionsById() {
    when(servers.findById(SERVER_ID)).thenReturn(Optional.of(server()));

    EffectivePermissions permissions = verifier.permissionsOf(SERVER_ID, OWNER);

    assertThat(permissions.granted()).containsExactly(Permission.ADMINISTRATOR);
  }

  @Test
  void shouldFailWithNotFoundWhenReportingPermissionsOfAMissingServer() {
    when(servers.findById(SERVER_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> verifier.permissionsOf(SERVER_ID, OWNER))
        .isInstanceOf(ServerNotFoundException.class)
        .hasMessage("Server not found with id " + SERVER_ID);
  }

  @Test
  void shouldNormalizeTheRequesterUsername() {
    grant(MEMBER, Permission.KICK_MEMBERS);

    String actor = verifier.require(server(), "  Lucia ", Permission.KICK_MEMBERS);

    assertThat(actor).isEqualTo(MEMBER);
    verify(members).existsByServerIdAndUsername(SERVER_ID, MEMBER);
  }

  @Test
  void shouldGrantAPermissionCarriedByAnyRoleOfTheActor() {
    // El permiso solo viene del rol de abajo: para el actor es suyo igual, porque lo que cuenta es
    // la unión de sus roles y no el rol que lo aporta.
    assignRoles(MEMBER, HIGH_ROLE_ID, LOW_ROLE_ID);
    stubPermissions(
        List.of(HIGH_ROLE_ID, LOW_ROLE_ID),
        Map.of(HIGH_ROLE_ID, Set.of(), LOW_ROLE_ID, Set.of(Permission.BAN_MEMBERS)));

    String actor =
        verifier.requireGrantablePermissions(server(), MEMBER, Set.of(Permission.BAN_MEMBERS));

    assertThat(actor).isEqualTo(MEMBER);
  }

  @Test
  void shouldRejectGrantingAPermissionThatNoRoleOfTheActorCarries() {
    assignRoles(MEMBER, HIGH_ROLE_ID, LOW_ROLE_ID);
    stubPermissions(
        List.of(HIGH_ROLE_ID, LOW_ROLE_ID),
        Map.of(HIGH_ROLE_ID, Set.of(), LOW_ROLE_ID, Set.of(Permission.BAN_MEMBERS)));

    assertThatThrownBy(
            () ->
                verifier.requireGrantablePermissions(
                    server(), MEMBER, Set.of(Permission.MANAGE_CHANNELS)))
        .isInstanceOf(ServerAccessDeniedException.class)
        .hasMessage(
            "User "
                + MEMBER
                + " cannot grant the 'manage_channels' permission in server "
                + SERVER_ID
                + " because none of their roles carries it");
  }

  @Test
  void shouldGrantEverythingToTheOwnerWithoutLookingAtRoles() {
    String actor =
        verifier.requireGrantablePermissions(server(), OWNER, Set.of(Permission.MANAGE_CHANNELS));

    assertThat(actor).isEqualTo(OWNER);
    verifyNoInteractions(memberRoles, rolePermissions);
  }

  @Test
  void shouldRevokeSendMessagesWhenTheMemberIsMuted() {
    grant(MEMBER, Permission.VIEW_CHANNELS, Permission.SEND_MESSAGES);
    ServerMuteRepositoryPort mutes = mock(ServerMuteRepositoryPort.class);
    Instant now = Instant.now();
    when(mutes.findActive(eq(SERVER_ID), eq(MEMBER), any()))
        .thenReturn(Optional.of(ServerMute.of(SERVER_ID, MEMBER, OWNER, now, now.plusSeconds(60))));
    ServerPermissionVerifier mutedVerifier =
        new ServerPermissionVerifier(
            members, memberRoles, rolePermissions, mutes, servers, Clock.systemUTC());

    EffectivePermissions permissions = mutedVerifier.permissionsOf(server(), MEMBER);

    assertThat(permissions.grants(Permission.VIEW_CHANNELS)).isTrue();
    assertThat(permissions.grants(Permission.SEND_MESSAGES)).isFalse();
    assertThat(mutedVerifier.isMuted(SERVER_ID, MEMBER)).isTrue();
    assertThat(mutedVerifier.isMuted(SERVER_ID, OWNER)).isFalse();
  }

  @Test
  void shouldReportBulkPermissionsForMembersAndTheOwner() {
    when(memberRoles.findByServerIdAndDeletedAtIsNull(SERVER_ID))
        .thenReturn(
            List.of(
                MemberRole.assign(SERVER_ID, MEMBER, ROLE_ID, OWNER),
                MemberRole.assign(SERVER_ID, "bruno", HIGH_ROLE_ID, OWNER)));
    when(rolePermissions.findByRoleIdIn(any()))
        .thenReturn(
            List.of(
                RolePermission.grant(ROLE_ID, Permission.VIEW_CHANNELS, OWNER),
                RolePermission.grant(HIGH_ROLE_ID, Permission.SEND_MESSAGES, OWNER)));

    Map<String, EffectivePermissions> permissions =
        verifier.permissionsOfMembers(server(), List.of(MEMBER, "bruno", OWNER, "  Lucia "));

    assertThat(permissions).containsOnlyKeys(MEMBER, "bruno", OWNER);
    assertThat(permissions.get(MEMBER).granted()).containsExactly(Permission.VIEW_CHANNELS);
    assertThat(permissions.get("bruno").granted()).containsExactly(Permission.SEND_MESSAGES);
    assertThat(permissions.get(OWNER).granted()).containsExactly(Permission.ADMINISTRATOR);
  }

  @Test
  void shouldRevokeSendMessagesForMutedMembersInBulk() {
    when(memberRoles.findByServerIdAndDeletedAtIsNull(SERVER_ID))
        .thenReturn(List.of(MemberRole.assign(SERVER_ID, MEMBER, ROLE_ID, OWNER)));
    when(rolePermissions.findByRoleIdIn(any()))
        .thenReturn(
            List.of(
                RolePermission.grant(ROLE_ID, Permission.VIEW_CHANNELS, OWNER),
                RolePermission.grant(ROLE_ID, Permission.SEND_MESSAGES, OWNER)));
    ServerMuteRepositoryPort mutes = mock(ServerMuteRepositoryPort.class);
    Instant now = Instant.now();
    when(mutes.findActiveByServerId(eq(SERVER_ID), any()))
        .thenReturn(List.of(ServerMute.of(SERVER_ID, MEMBER, OWNER, now, now.plusSeconds(60))));
    ServerPermissionVerifier mutedVerifier =
        new ServerPermissionVerifier(
            members, memberRoles, rolePermissions, mutes, servers, Clock.systemUTC());

    Map<String, EffectivePermissions> permissions =
        mutedVerifier.permissionsOfMembers(server(), List.of(MEMBER));

    assertThat(permissions.get(MEMBER).grants(Permission.VIEW_CHANNELS)).isTrue();
    assertThat(permissions.get(MEMBER).grants(Permission.SEND_MESSAGES)).isFalse();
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

  /** Asigna varios roles al mismo miembro, que es el caso que resuelve la unión. */
  private void assignRoles(String username, Long... roleIds) {
    when(memberRoles.findByServerIdAndMemberUsernameAndDeletedAtIsNull(SERVER_ID, username))
        .thenReturn(
            Arrays.stream(roleIds)
                .map(roleId -> MemberRole.assign(SERVER_ID, username, roleId, username))
                .toList());
  }

  /** Responde la consulta de permisos para la lista de roles del miembro, que va en ese orden. */
  private void stubPermissions(List<Long> roleIds, Map<Long, Set<Permission>> permissionsByRole) {
    List<RolePermission> rows =
        permissionsByRole.entrySet().stream()
            .flatMap(
                entry ->
                    entry.getValue().stream()
                        .map(permission -> RolePermission.grant(entry.getKey(), permission, OWNER)))
            .toList();
    when(rolePermissions.findByRoleIdIn(roleIds)).thenReturn(rows);
  }

  private Server server() {
    Instant now = Instant.now();
    return new Server(SERVER_ID, "Dev", null, OWNER, null, now, OWNER, now, OWNER, null, null);
  }
}
