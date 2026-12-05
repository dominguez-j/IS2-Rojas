package com.discordia.server.application.usecase.role;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.role.AssignRoleToMemberCommand;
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
import com.discordia.server.domain.exception.InvalidUsernameException;
import com.discordia.server.domain.exception.member.MemberNotFoundException;
import com.discordia.server.domain.exception.role.EveryoneRoleProtectedException;
import com.discordia.server.domain.exception.role.MemberRoleAlreadyAssignedException;
import com.discordia.server.domain.exception.role.RoleHierarchyViolationException;
import com.discordia.server.domain.exception.role.RoleNotFoundException;
import com.discordia.server.domain.exception.role.RoleServerMismatchException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Role;
import com.discordia.server.domain.model.RolePermission;
import com.discordia.server.domain.model.Server;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AssignRoleToMemberServiceTest {

  private RoleRepositoryPort roleRepositoryPort;
  private MemberRoleRepositoryPort memberRoleRepositoryPort;
  private ServerMemberRepositoryPort serverMemberRepositoryPort;
  private ServerRepositoryPort serverRepositoryPort;
  private RolePermissionRepositoryPort rolePermissionRepositoryPort;
  private ModerationAuditLoggerPort audit;
  private AssignRoleToMemberService service;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final UUID OTHER_SERVER_ID =
      UUID.fromString("00000000-0000-0000-0000-000000000200");
  private static final String OWNER = "mateo";
  private static final String MEMBER = "lucia";
  private static final Long ROLE_ID = 7L;

  @BeforeEach
  void setUp() {
    roleRepositoryPort = org.mockito.Mockito.mock(RoleRepositoryPort.class);
    memberRoleRepositoryPort = org.mockito.Mockito.mock(MemberRoleRepositoryPort.class);
    serverMemberRepositoryPort = org.mockito.Mockito.mock(ServerMemberRepositoryPort.class);
    serverRepositoryPort = org.mockito.Mockito.mock(ServerRepositoryPort.class);
    rolePermissionRepositoryPort = org.mockito.Mockito.mock(RolePermissionRepositoryPort.class);
    audit = org.mockito.Mockito.mock(ModerationAuditLoggerPort.class);
    service =
        new AssignRoleToMemberService(
            roleRepositoryPort,
            memberRoleRepositoryPort,
            serverMemberRepositoryPort,
            new ServerPermissionVerifier(
                serverMemberRepositoryPort,
                memberRoleRepositoryPort,
                rolePermissionRepositoryPort,
                org.mockito.Mockito.mock(ServerMuteRepositoryPort.class),
                serverRepositoryPort,
                Clock.systemUTC()),
            new MemberHierarchyChecker(memberRoleRepositoryPort, roleRepositoryPort),
            serverRepositoryPort,
            rolePermissionRepositoryPort,
            audit,
            org.mockito.Mockito.mock(AuthorizationChangeNotifier.class),
            Clock.systemUTC());
  }

  @Test
  void shouldAssignRoleToMember() {
    stubRoleOf(SERVER_ID);
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, MEMBER))
        .thenReturn(true);
    when(memberRoleRepositoryPort.save(any(MemberRole.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    MemberRole result =
        service.execute(new AssignRoleToMemberCommand(SERVER_ID, MEMBER, ROLE_ID), OWNER);

    assertThat(result.memberUsername()).isEqualTo(MEMBER);
    assertThat(result.roleId()).isEqualTo(ROLE_ID);
    assertThat(result.createdBy()).isEqualTo(OWNER);

    verify(audit)
        .log(
            argThat(
                entry ->
                    entry.serverId().equals(SERVER_ID)
                        && entry.actor().equals(OWNER)
                        && entry.action() == ModerationAction.ROLE_ASSIGNED
                        && "Moderador".equals(entry.roleName())
                        && MEMBER.equals(entry.target())));
  }

  @Test
  void shouldNormalizeMemberUsername() {
    stubRoleOf(SERVER_ID);
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, "lucia"))
        .thenReturn(true);
    when(memberRoleRepositoryPort.save(any(MemberRole.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    MemberRole result =
        service.execute(new AssignRoleToMemberCommand(SERVER_ID, "  Lucia ", ROLE_ID), OWNER);

    assertThat(result.memberUsername()).isEqualTo("lucia");
  }

  @Test
  void shouldRejectNonOwner() {
    stubRoleOf(SERVER_ID);

    assertThatThrownBy(
            () ->
                service.execute(new AssignRoleToMemberCommand(SERVER_ID, MEMBER, ROLE_ID), "other"))
        .isInstanceOf(ServerAccessDeniedException.class);

    verify(memberRoleRepositoryPort, never()).save(any());
  }

  @Test
  void shouldRejectRoleOfAnotherServer() {
    // El actor es propietario del servidor de la ruta, pero el rol pertenece a otro.
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server(SERVER_ID)));
    stubRoleOwnedBy(OTHER_SERVER_ID);

    assertThatThrownBy(
            () -> service.execute(new AssignRoleToMemberCommand(SERVER_ID, MEMBER, ROLE_ID), OWNER))
        .isInstanceOf(RoleServerMismatchException.class);

    verify(memberRoleRepositoryPort, never()).save(any());
  }

  @Test
  void shouldRejectNonMember() {
    stubRoleOf(SERVER_ID);
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, MEMBER))
        .thenReturn(false);

    assertThatThrownBy(
            () -> service.execute(new AssignRoleToMemberCommand(SERVER_ID, MEMBER, ROLE_ID), OWNER))
        .isInstanceOf(MemberNotFoundException.class);
  }

  @Test
  void shouldRejectDuplicatedAssignment() {
    stubRoleOf(SERVER_ID);
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, MEMBER))
        .thenReturn(true);
    when(memberRoleRepositoryPort.findAnyByServerIdAndUsernameAndRoleId(SERVER_ID, MEMBER, ROLE_ID))
        .thenReturn(Optional.of(MemberRole.assign(SERVER_ID, MEMBER, ROLE_ID, OWNER)));

    assertThatThrownBy(
            () -> service.execute(new AssignRoleToMemberCommand(SERVER_ID, MEMBER, ROLE_ID), OWNER))
        .isInstanceOf(MemberRoleAlreadyAssignedException.class);
  }

  /**
   * La fila dada de baja sigue ocupando la PK (server_id, member_username, role_id): reasignar el
   * mismo rol tiene que reactivarla, porque un INSERT violaría esa clave.
   */
  @Test
  void shouldReviveDeletedAssignmentInsteadOfInserting() {
    stubRoleOf(SERVER_ID);
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, MEMBER))
        .thenReturn(true);
    when(memberRoleRepositoryPort.findAnyByServerIdAndUsernameAndRoleId(SERVER_ID, MEMBER, ROLE_ID))
        .thenReturn(
            Optional.of(MemberRole.assign(SERVER_ID, MEMBER, ROLE_ID, OWNER).markDeleted(OWNER)));
    when(memberRoleRepositoryPort.save(any(MemberRole.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    MemberRole result =
        service.execute(new AssignRoleToMemberCommand(SERVER_ID, MEMBER, ROLE_ID), OWNER);

    assertThat(result.isActive()).isTrue();
    assertThat(result.deletedAt()).isNull();
    assertThat(result.createdBy()).isEqualTo(OWNER);
  }

  @Test
  void shouldFailWhenRoleDoesNotExist() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server(SERVER_ID)));
    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () -> service.execute(new AssignRoleToMemberCommand(SERVER_ID, MEMBER, ROLE_ID), OWNER))
        .isInstanceOf(RoleNotFoundException.class);
  }

  /**
   * @everyone lo tiene todo miembro al ingresar: asignarlo a mano no tiene sentido y el 409 tiene
   *     que ser el del rol protegido, no el de "ya asignado".
   */
  @Test
  void shouldRejectAssigningTheEveryoneRole() {
    stubEveryoneRoleOf(SERVER_ID);

    assertThatThrownBy(
            () -> service.execute(new AssignRoleToMemberCommand(SERVER_ID, MEMBER, ROLE_ID), OWNER))
        .isInstanceOf(EveryoneRoleProtectedException.class);

    verify(serverMemberRepositoryPort, never()).existsByServerIdAndUsername(any(), any());
    verify(memberRoleRepositoryPort, never()).save(any());
  }

  @Test
  void shouldRejectInvalidMemberUsernameBeforeTouchingTheRole() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server(SERVER_ID)));

    assertThatThrownBy(
            () -> service.execute(new AssignRoleToMemberCommand(SERVER_ID, "0", ROLE_ID), OWNER))
        .isInstanceOf(InvalidUsernameException.class);

    verify(roleRepositoryPort, never()).findById(any());
    verify(memberRoleRepositoryPort, never()).save(any());
  }

  private void stubRoleOf(UUID serverId) {
    when(serverRepositoryPort.findById(serverId)).thenReturn(Optional.of(server(serverId)));
    stubRoleOwnedBy(serverId);
  }

  private void stubRoleOwnedBy(UUID serverId) {
    Instant now = Instant.now();
    Role role =
        new Role(ROLE_ID, serverId, "Moderador", "#5B6EF5", 0, now, OWNER, now, OWNER, null, null);
    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.of(role));
  }

  private void stubEveryoneRoleOf(UUID serverId) {
    when(serverRepositoryPort.findById(serverId)).thenReturn(Optional.of(server(serverId)));
    Instant now = Instant.now();
    Role everyone =
        new Role(ROLE_ID, serverId, "@everyone", "#99AAB5", 0, now, OWNER, now, OWNER, null, null);
    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.of(everyone));
  }

  private Server server(UUID serverId) {
    Instant now = Instant.now();
    return new Server(serverId, "server", null, OWNER, null, now, OWNER, now, OWNER, null, null);
  }

  @Test
  void shouldRejectAssigningAnAdministratorRoleWithOnlyManageRoles() {
    // El caso reportado: con manage_roles alcanzaba para darse a uno mismo un rol con
    // administrator, aunque esté por debajo del propio en la jerarquía.
    grantManageRolesToActorAt(5);
    stubTargetRoleAt(1, Permission.ADMINISTRATOR);

    assertThatThrownBy(
            () -> service.execute(new AssignRoleToMemberCommand(SERVER_ID, ACTOR, ROLE_ID), ACTOR))
        .isInstanceOf(ServerAccessDeniedException.class)
        .hasMessageContaining("administrator");

    verify(memberRoleRepositoryPort, never()).save(any());
  }

  @Test
  void shouldLetAnAdministratorAssignAnAdministratorRoleBelowTheirOwn() {
    grantManageRolesToActorAt(5, Permission.ADMINISTRATOR);
    stubTargetRoleAt(1, Permission.ADMINISTRATOR);
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, MEMBER))
        .thenReturn(true);
    when(memberRoleRepositoryPort.save(any(MemberRole.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    MemberRole result =
        service.execute(new AssignRoleToMemberCommand(SERVER_ID, MEMBER, ROLE_ID), ACTOR);

    assertThat(result.roleId()).isEqualTo(ROLE_ID);
  }

  @Test
  void shouldRejectAssigningARoleAboveTheActorsHighestRole() {
    grantManageRolesToActorAt(2);
    stubTargetRoleAt(3);

    assertThatThrownBy(
            () -> service.execute(new AssignRoleToMemberCommand(SERVER_ID, MEMBER, ROLE_ID), ACTOR))
        .isInstanceOf(RoleHierarchyViolationException.class);

    verify(memberRoleRepositoryPort, never()).save(any());
  }

  @Test
  void shouldLetManageRolesAssignARoleBelowTheActorsHighestRole() {
    grantManageRolesToActorAt(3);
    stubTargetRoleAt(1);
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, MEMBER))
        .thenReturn(true);
    when(memberRoleRepositoryPort.save(any(MemberRole.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    MemberRole result =
        service.execute(new AssignRoleToMemberCommand(SERVER_ID, MEMBER, ROLE_ID), ACTOR);

    assertThat(result.memberUsername()).isEqualTo(MEMBER);
  }

  private static final String ACTOR = "nico";
  private static final Long ACTOR_ROLE_ID = 3L;

  /**
   * {@code nico} no es propietario: es miembro y tiene {@code manage_roles} (más los permisos extra
   * indicados) desde un rol propio en la posición dada.
   */
  private void grantManageRolesToActorAt(int position, Permission... extra) {
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, ACTOR)).thenReturn(true);
    when(memberRoleRepositoryPort.findByServerIdAndMemberUsernameAndDeletedAtIsNull(
            SERVER_ID, ACTOR))
        .thenReturn(List.of(MemberRole.assign(SERVER_ID, ACTOR, ACTOR_ROLE_ID, OWNER)));
    when(roleRepositoryPort.findById(ACTOR_ROLE_ID))
        .thenReturn(Optional.of(roleAt(ACTOR_ROLE_ID, "Moderador", position)));
    List<RolePermission> granted = new java.util.ArrayList<>();
    granted.add(RolePermission.grant(ACTOR_ROLE_ID, Permission.MANAGE_ROLES, OWNER));
    for (Permission permission : extra) {
      granted.add(RolePermission.grant(ACTOR_ROLE_ID, permission, OWNER));
    }
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(ACTOR_ROLE_ID))).thenReturn(granted);
  }

  /** El rol que se asigna o quita, en la posición dada y con los permisos indicados. */
  private void stubTargetRoleAt(int position, Permission... permissions) {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server(SERVER_ID)));
    when(roleRepositoryPort.findById(ROLE_ID))
        .thenReturn(Optional.of(roleAt(ROLE_ID, "Objetivo", position)));
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(ROLE_ID)))
        .thenReturn(
            java.util.Arrays.stream(permissions)
                .map(permission -> RolePermission.grant(ROLE_ID, permission, OWNER))
                .toList());
  }

  private Role roleAt(Long id, String name, int position) {
    Instant now = Instant.now();
    return new Role(id, SERVER_ID, name, "#5B6EF5", position, now, OWNER, now, OWNER, null, null);
  }
}
