package com.discordia.server.application.usecase.role;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.role.RemoveRoleFromMemberCommand;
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
import com.discordia.server.domain.exception.role.EveryoneRoleProtectedException;
import com.discordia.server.domain.exception.role.MemberRoleNotAssignedException;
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

class RemoveRoleFromMemberServiceTest {

  private RoleRepositoryPort roleRepositoryPort;
  private MemberRoleRepositoryPort memberRoleRepositoryPort;
  private ServerRepositoryPort serverRepositoryPort;
  private ServerMemberRepositoryPort serverMemberRepositoryPort;
  private RolePermissionRepositoryPort rolePermissionRepositoryPort;
  private ModerationAuditLoggerPort audit;
  private RemoveRoleFromMemberService service;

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
    serverRepositoryPort = org.mockito.Mockito.mock(ServerRepositoryPort.class);
    serverMemberRepositoryPort = org.mockito.Mockito.mock(ServerMemberRepositoryPort.class);
    rolePermissionRepositoryPort = org.mockito.Mockito.mock(RolePermissionRepositoryPort.class);
    audit = org.mockito.Mockito.mock(ModerationAuditLoggerPort.class);
    service =
        new RemoveRoleFromMemberService(
            roleRepositoryPort,
            memberRoleRepositoryPort,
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
  void shouldRemoveRoleFromMember() {
    stubRoleOf(SERVER_ID);
    when(memberRoleRepositoryPort.findByServerIdAndUsernameAndRoleId(SERVER_ID, MEMBER, ROLE_ID))
        .thenReturn(Optional.of(MemberRole.assign(SERVER_ID, MEMBER, ROLE_ID, OWNER)));
    when(memberRoleRepositoryPort.save(any(MemberRole.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    MemberRole result =
        service.execute(new RemoveRoleFromMemberCommand(SERVER_ID, MEMBER, ROLE_ID), OWNER);

    assertThat(result.deletedAt()).isNotNull();
    assertThat(result.deletedBy()).isEqualTo(OWNER);

    verify(audit)
        .log(
            argThat(
                entry ->
                    entry.serverId().equals(SERVER_ID)
                        && entry.actor().equals(OWNER)
                        && entry.action() == ModerationAction.ROLE_REVOKED
                        && "Moderador".equals(entry.roleName())
                        && MEMBER.equals(entry.target())));
  }

  @Test
  void shouldRejectNonOwner() {
    stubRoleOf(SERVER_ID);

    assertThatThrownBy(
            () ->
                service.execute(
                    new RemoveRoleFromMemberCommand(SERVER_ID, MEMBER, ROLE_ID), "other"))
        .isInstanceOf(ServerAccessDeniedException.class);

    verify(memberRoleRepositoryPort, never()).save(any());
  }

  @Test
  void shouldRejectRoleOfAnotherServer() {
    // El actor es propietario del servidor de la ruta, pero el rol pertenece a otro.
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server(SERVER_ID)));
    stubRoleOwnedBy(OTHER_SERVER_ID);

    assertThatThrownBy(
            () ->
                service.execute(new RemoveRoleFromMemberCommand(SERVER_ID, MEMBER, ROLE_ID), OWNER))
        .isInstanceOf(RoleServerMismatchException.class);
  }

  @Test
  void shouldFailWhenRoleDoesNotExist() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server(SERVER_ID)));
    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () ->
                service.execute(new RemoveRoleFromMemberCommand(SERVER_ID, MEMBER, ROLE_ID), OWNER))
        .isInstanceOf(RoleNotFoundException.class);
  }

  @Test
  void shouldFailWhenAssignmentDoesNotExist() {
    stubRoleOf(SERVER_ID);

    assertThatThrownBy(
            () ->
                service.execute(new RemoveRoleFromMemberCommand(SERVER_ID, MEMBER, ROLE_ID), OWNER))
        .isInstanceOf(MemberRoleNotAssignedException.class);
  }

  @Test
  void shouldFailWhenAssignmentIsAlreadyDeleted() {
    stubRoleOf(SERVER_ID);
    when(memberRoleRepositoryPort.findByServerIdAndUsernameAndRoleId(SERVER_ID, MEMBER, ROLE_ID))
        .thenReturn(
            Optional.of(MemberRole.assign(SERVER_ID, MEMBER, ROLE_ID, OWNER).markDeleted(OWNER)));

    assertThatThrownBy(
            () ->
                service.execute(new RemoveRoleFromMemberCommand(SERVER_ID, MEMBER, ROLE_ID), OWNER))
        .isInstanceOf(MemberRoleNotAssignedException.class);
  }

  /**
   * @everyone es el rol que hereda todo el mundo: sacarlo a un miembro lo dejaría sin los permisos
   *     base, así que el intento se rechaza antes de buscar la asignación.
   */
  @Test
  void shouldRejectRemovingTheEveryoneRole() {
    stubEveryoneRoleOf(SERVER_ID);

    assertThatThrownBy(
            () ->
                service.execute(new RemoveRoleFromMemberCommand(SERVER_ID, MEMBER, ROLE_ID), OWNER))
        .isInstanceOf(EveryoneRoleProtectedException.class);

    verify(memberRoleRepositoryPort, never())
        .findByServerIdAndUsernameAndRoleId(any(), any(), any());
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
  void shouldRejectRemovingAnAdministratorRoleWithOnlyManageRoles() {
    grantManageRolesToActorAt(5);
    stubTargetRoleAt(1, Permission.ADMINISTRATOR);
    stubActiveAssignment();

    assertThatThrownBy(
            () ->
                service.execute(new RemoveRoleFromMemberCommand(SERVER_ID, MEMBER, ROLE_ID), ACTOR))
        .isInstanceOf(ServerAccessDeniedException.class)
        .hasMessageContaining("administrator");

    verify(memberRoleRepositoryPort, never()).save(any());
  }

  @Test
  void shouldRejectRemovingARoleAboveTheActorsHighestRole() {
    grantManageRolesToActorAt(2);
    stubTargetRoleAt(3);
    stubActiveAssignment();

    assertThatThrownBy(
            () ->
                service.execute(new RemoveRoleFromMemberCommand(SERVER_ID, MEMBER, ROLE_ID), ACTOR))
        .isInstanceOf(RoleHierarchyViolationException.class);

    verify(memberRoleRepositoryPort, never()).save(any());
  }

  @Test
  void shouldLetManageRolesRemoveARoleBelowTheActorsHighestRole() {
    grantManageRolesToActorAt(3);
    stubTargetRoleAt(1);
    stubActiveAssignment();
    when(memberRoleRepositoryPort.save(any(MemberRole.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    MemberRole result =
        service.execute(new RemoveRoleFromMemberCommand(SERVER_ID, MEMBER, ROLE_ID), ACTOR);

    assertThat(result.deletedAt()).isNotNull();
  }

  private void stubActiveAssignment() {
    when(memberRoleRepositoryPort.findByServerIdAndUsernameAndRoleId(SERVER_ID, MEMBER, ROLE_ID))
        .thenReturn(Optional.of(MemberRole.assign(SERVER_ID, MEMBER, ROLE_ID, OWNER)));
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
