package com.discordia.server.application.usecase.role;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.role.DeleteRoleCommand;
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
import com.discordia.server.domain.exception.role.DefaultRoleDeletionException;
import com.discordia.server.domain.exception.role.EveryoneRoleProtectedException;
import com.discordia.server.domain.exception.role.RoleHierarchyViolationException;
import com.discordia.server.domain.exception.role.RoleNotFoundException;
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

class DeleteRoleServiceTest {

  private RoleRepositoryPort roleRepositoryPort;
  private ServerRepositoryPort serverRepositoryPort;
  private ServerMemberRepositoryPort serverMemberRepositoryPort;
  private MemberRoleRepositoryPort memberRoleRepositoryPort;
  private RolePermissionRepositoryPort rolePermissionRepositoryPort;
  private ModerationAuditLoggerPort audit;
  private DeleteRoleService service;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final String OWNER = "mateo";
  private static final String ADMIN = "ana";
  private static final Long ROLE_ID = 7L;
  private static final Long ACTOR_ROLE_ID = 8L;

  /** Otro rol del mismo servidor, para el caso de "otro rol es el por defecto". */
  private static final Long OTHER_ROLE_ID = 9L;

  @BeforeEach
  void setUp() {
    roleRepositoryPort = org.mockito.Mockito.mock(RoleRepositoryPort.class);
    serverRepositoryPort = org.mockito.Mockito.mock(ServerRepositoryPort.class);
    serverMemberRepositoryPort = org.mockito.Mockito.mock(ServerMemberRepositoryPort.class);
    memberRoleRepositoryPort = org.mockito.Mockito.mock(MemberRoleRepositoryPort.class);
    rolePermissionRepositoryPort = org.mockito.Mockito.mock(RolePermissionRepositoryPort.class);
    audit = org.mockito.Mockito.mock(ModerationAuditLoggerPort.class);
    service =
        new DeleteRoleService(
            roleRepositoryPort,
            serverRepositoryPort,
            new ServerPermissionVerifier(
                serverMemberRepositoryPort,
                memberRoleRepositoryPort,
                rolePermissionRepositoryPort,
                org.mockito.Mockito.mock(ServerMuteRepositoryPort.class),
                serverRepositoryPort,
                Clock.systemUTC()),
            new MemberHierarchyChecker(memberRoleRepositoryPort, roleRepositoryPort),
            audit,
            org.mockito.Mockito.mock(AuthorizationChangeNotifier.class),
            Clock.systemUTC());
  }

  @Test
  void shouldSoftDeleteRoleAndItsAssignments() {
    stubExistingRole();
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    Role result = service.execute(new DeleteRoleCommand(ROLE_ID), OWNER);

    assertThat(result.deletedAt()).isNotNull();
    assertThat(result.deletedBy()).isEqualTo(OWNER);
    verify(roleRepositoryPort).softDeleteAssignmentsByRoleId(ROLE_ID, OWNER);
    verify(audit)
        .log(
            argThat(
                entry ->
                    entry.serverId().equals(SERVER_ID)
                        && entry.actor().equals(OWNER)
                        && entry.action() == ModerationAction.ROLE_DELETED
                        && "Moderador".equals(entry.roleName())
                        && entry.target() == null));
  }

  @Test
  void shouldRejectNonOwner() {
    stubExistingRole();

    assertThatThrownBy(() -> service.execute(new DeleteRoleCommand(ROLE_ID), "other"))
        .isInstanceOf(ServerAccessDeniedException.class);

    verify(roleRepositoryPort, never()).save(any());
    verify(roleRepositoryPort, never()).softDeleteAssignmentsByRoleId(any(), any());
  }

  @Test
  void shouldRejectDeletingARoleAboveYourOwn() {
    // Borrar es la operación de jerarquía más fuerte: ADMIN es Moderador (1) y el rol que intenta
    // borrar está en 5. El propietario (OWNER) queda por encima y sí puede.
    Instant now = Instant.now();
    Role target =
        new Role(ROLE_ID, SERVER_ID, "Admin", "#5B6EF5", 5, now, OWNER, now, OWNER, null, null);
    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.of(target));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, ADMIN)).thenReturn(true);
    when(memberRoleRepositoryPort.findByServerIdAndMemberUsernameAndDeletedAtIsNull(
            SERVER_ID, ADMIN))
        .thenReturn(List.of(MemberRole.assign(SERVER_ID, ADMIN, ACTOR_ROLE_ID, OWNER)));
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(ACTOR_ROLE_ID)))
        .thenReturn(List.of(RolePermission.grant(ACTOR_ROLE_ID, Permission.MANAGE_ROLES, OWNER)));
    when(roleRepositoryPort.findById(ACTOR_ROLE_ID))
        .thenReturn(
            Optional.of(
                new Role(
                    ACTOR_ROLE_ID,
                    SERVER_ID,
                    "Moderador",
                    "#5B6EF5",
                    1,
                    now,
                    OWNER,
                    now,
                    OWNER,
                    null,
                    null)));

    assertThatThrownBy(() -> service.execute(new DeleteRoleCommand(ROLE_ID), ADMIN))
        .isInstanceOf(RoleHierarchyViolationException.class)
        .hasMessage("Cannot edit a role that is above your own in the hierarchy");

    verify(roleRepositoryPort, never()).save(any(Role.class));
  }

  @Test
  void shouldRejectDeletingTheEveryoneRole() {
    Instant now = Instant.now();
    Role everyone =
        new Role(
            ROLE_ID,
            SERVER_ID,
            Role.EVERYONE_NAME,
            "#99AAB5",
            Role.EVERYONE_POSITION,
            now,
            OWNER,
            now,
            OWNER,
            null,
            null);
    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.of(everyone));

    assertThatThrownBy(() -> service.execute(new DeleteRoleCommand(ROLE_ID), OWNER))
        .isInstanceOf(EveryoneRoleProtectedException.class);

    verify(roleRepositoryPort, never()).save(any());
    verify(roleRepositoryPort, never()).softDeleteAssignmentsByRoleId(any(), any());
  }

  @Test
  void shouldFailWhenRoleDoesNotExist() {
    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.execute(new DeleteRoleCommand(ROLE_ID), OWNER))
        .isInstanceOf(RoleNotFoundException.class);
  }

  /**
   * Borrar el rol por defecto dejaría `servers.default_role_id` apuntando a un rol dado de baja: el
   * borrado es lógico, la FK no lo frena y el síntoma (los miembros nuevos sin ese rol) aparece
   * después y en silencio.
   */
  @Test
  void shouldRejectDeletingTheRoleConfiguredAsDefault() {
    stubExistingRole();
    when(serverRepositoryPort.findById(SERVER_ID))
        .thenReturn(Optional.of(serverWithDefaultRole(ROLE_ID)));

    assertThatThrownBy(() -> service.execute(new DeleteRoleCommand(ROLE_ID), OWNER))
        .isInstanceOf(DefaultRoleDeletionException.class)
        .hasMessage(
            "Cannot delete the role configured as the server's default role; unset it as the"
                + " default role first");

    verify(roleRepositoryPort, never()).save(any());
    verify(roleRepositoryPort, never()).softDeleteAssignmentsByRoleId(any(), any());
  }

  /** La vía soportada es desconfigurarlo primero: con `defaultRoleId` en null el borrado pasa. */
  @Test
  void shouldAllowDeletingTheRoleOnceItIsNoLongerTheDefault() {
    stubExistingRole();
    when(serverRepositoryPort.findById(SERVER_ID))
        .thenReturn(Optional.of(serverWithDefaultRole(null)));
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    Role result = service.execute(new DeleteRoleCommand(ROLE_ID), OWNER);

    assertThat(result.deletedAt()).isNotNull();
  }

  /** Un rol cualquiera del servidor se borra aunque otro sea el por defecto. */
  @Test
  void shouldAllowDeletingAnotherRoleWhileOneIsTheDefault() {
    stubExistingRole();
    when(serverRepositoryPort.findById(SERVER_ID))
        .thenReturn(Optional.of(serverWithDefaultRole(OTHER_ROLE_ID)));
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    Role result = service.execute(new DeleteRoleCommand(ROLE_ID), OWNER);

    assertThat(result.deletedAt()).isNotNull();
  }

  private void stubExistingRole() {
    Instant now = Instant.now();
    Role role =
        new Role(ROLE_ID, SERVER_ID, "Moderador", "#5B6EF5", 0, now, OWNER, now, OWNER, null, null);
    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.of(role));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
  }

  private Server server() {
    return serverWithDefaultRole(null);
  }

  /**
   * El servidor con el rol por defecto configurado (o ninguno, si {@code defaultRoleId} es null).
   */
  private Server serverWithDefaultRole(Long defaultRoleId) {
    Instant now = Instant.now();
    return new Server(
        SERVER_ID, "server", null, OWNER, defaultRoleId, now, OWNER, now, OWNER, null, null);
  }
}
