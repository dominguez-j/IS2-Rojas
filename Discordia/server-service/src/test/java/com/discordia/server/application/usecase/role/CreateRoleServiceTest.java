package com.discordia.server.application.usecase.role;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.role.CreateRoleCommand;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.role.RoleWithPermissions;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.role.RoleAlreadyExistsException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Role;
import com.discordia.server.domain.model.RolePermission;
import com.discordia.server.domain.model.Server;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class CreateRoleServiceTest {

  private RoleRepositoryPort roleRepositoryPort;
  private RolePermissionRepositoryPort rolePermissionRepositoryPort;
  private ServerRepositoryPort serverRepositoryPort;
  private ServerMemberRepositoryPort serverMemberRepositoryPort;
  private MemberRoleRepositoryPort memberRoleRepositoryPort;
  private ModerationAuditLoggerPort audit;
  private CreateRoleService service;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final String OWNER = "mateo";
  private static final String MODERATOR = "ana";
  private static final Long ROLE_ID = 7L;
  private static final Long EVERYONE_ROLE_ID = 1L;

  @BeforeEach
  void setUp() {
    roleRepositoryPort = org.mockito.Mockito.mock(RoleRepositoryPort.class);
    rolePermissionRepositoryPort = org.mockito.Mockito.mock(RolePermissionRepositoryPort.class);
    serverRepositoryPort = org.mockito.Mockito.mock(ServerRepositoryPort.class);
    serverMemberRepositoryPort = org.mockito.Mockito.mock(ServerMemberRepositoryPort.class);
    memberRoleRepositoryPort = org.mockito.Mockito.mock(MemberRoleRepositoryPort.class);
    audit = org.mockito.Mockito.mock(ModerationAuditLoggerPort.class);
    service =
        new CreateRoleService(
            roleRepositoryPort,
            rolePermissionRepositoryPort,
            new ServerPermissionVerifier(
                serverMemberRepositoryPort,
                memberRoleRepositoryPort,
                rolePermissionRepositoryPort,
                org.mockito.Mockito.mock(ServerMuteRepositoryPort.class),
                serverRepositoryPort,
                Clock.systemUTC()),
            serverRepositoryPort,
            audit,
            Clock.systemUTC());
  }

  @Test
  void shouldCreateRoleForOwner() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    // El rol nuevo entra justo sobre @everyone, que ocupa la posición 0.
    when(roleRepositoryPort.findByServerId(SERVER_ID))
        .thenReturn(List.of(role(EVERYONE_ROLE_ID, "@everyone", 0), role(ROLE_ID, "Admin", 2)));

    RoleWithPermissions result =
        service.execute(new CreateRoleCommand(SERVER_ID, "Moderador", "#5B6EF5", Set.of()), OWNER);

    assertThat(result.role().name()).isEqualTo("Moderador");
    assertThat(result.role().color()).isEqualTo("#5B6EF5");
    assertThat(result.role().position()).isEqualTo(1);
    assertThat(result.role().createdBy()).isEqualTo(OWNER);
    // Sin permisos explícitos, el rol arranca con el set por defecto.
    assertThat(result.permissions())
        .containsExactlyInAnyOrderElementsOf(Role.DEFAULT_ROLE_PERMISSIONS);

    verify(audit)
        .log(
            argThat(
                entry ->
                    entry.serverId().equals(SERVER_ID)
                        && entry.actor().equals(OWNER)
                        && entry.action() == ModerationAction.ROLE_CREATED
                        && "Moderador".equals(entry.roleName())
                        && entry.target() == null));
  }

  @Test
  void shouldGrantTheRequestedPermissionsToTheNewRole() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(roleRepositoryPort.findMaxPositionByServerId(SERVER_ID)).thenReturn(1);
    // El guardado devuelve el rol con su id: los permisos se otorgan contra ese id.
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> withRoleId(invocation.getArgument(0), 42L));
    when(rolePermissionRepositoryPort.save(any(RolePermission.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    RoleWithPermissions result =
        service.execute(
            new CreateRoleCommand(
                SERVER_ID, "Moderador", "#5B6EF5", Set.of(Permission.VIEW_CHANNELS)),
            OWNER);

    assertThat(result.permissions()).containsExactly(Permission.VIEW_CHANNELS);
    verify(rolePermissionRepositoryPort)
        .save(
            argThat(
                permission ->
                    permission.roleId().equals(42L)
                        && permission.permission() == Permission.VIEW_CHANNELS
                        && permission.isActive()));
  }

  @Test
  void shouldRejectANonMember() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, "other"))
        .thenReturn(false);

    assertThatThrownBy(
            () ->
                service.execute(
                    new CreateRoleCommand(SERVER_ID, "Moderador", "#5B6EF5", Set.of()), "other"))
        .isInstanceOf(ServerAccessDeniedException.class)
        .hasMessage("Only members of server " + SERVER_ID + " can perform this action");

    verify(roleRepositoryPort, never()).save(any());
    verify(rolePermissionRepositoryPort, never()).save(any());
  }

  @Test
  void shouldRejectAMemberWithoutManageRoles() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    grant(MODERATOR, Permission.VIEW_CHANNELS);

    assertThatThrownBy(
            () ->
                service.execute(
                    new CreateRoleCommand(SERVER_ID, "Moderador", "#5B6EF5", Set.of()), MODERATOR))
        .isInstanceOf(ServerAccessDeniedException.class)
        .hasMessage(
            "User " + MODERATOR + " lacks the 'manage_roles' permission in server " + SERVER_ID);

    verify(roleRepositoryPort, never()).save(any());
    verify(rolePermissionRepositoryPort, never()).save(any());
  }

  @Test
  void shouldCreateRoleForAMemberWithManageRoles() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(roleRepositoryPort.findMaxPositionByServerId(SERVER_ID)).thenReturn(1);
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    grant(MODERATOR, Permission.MANAGE_ROLES);

    RoleWithPermissions result =
        service.execute(
            new CreateRoleCommand(SERVER_ID, "Moderador", "#5B6EF5", Set.of()), MODERATOR);

    assertThat(result.role().createdBy()).isEqualTo(MODERATOR);
  }

  @Test
  void shouldCreateRoleForAnAdministrator() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(roleRepositoryPort.findMaxPositionByServerId(SERVER_ID)).thenReturn(1);
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    grant(MODERATOR, Permission.ADMINISTRATOR);

    RoleWithPermissions result =
        service.execute(
            new CreateRoleCommand(SERVER_ID, "Moderador", "#5B6EF5", Set.of()), MODERATOR);

    assertThat(result.role().createdBy()).isEqualTo(MODERATOR);
  }

  @Test
  void shouldCreateTheNewRoleJustAboveEveryoneAndShiftTheOthersUp() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(roleRepositoryPort.findByServerId(SERVER_ID))
        .thenReturn(List.of(role(EVERYONE_ROLE_ID, "@everyone", 0), role(ROLE_ID, "Admin", 1)));

    RoleWithPermissions result =
        service.execute(new CreateRoleCommand(SERVER_ID, "Moderador", "#5B6EF5", Set.of()), OWNER);

    // @everyone no se mueve y el rol nuevo entra en 1; Admin queda corrido a 2.
    assertThat(result.role().position()).isEqualTo(1);
    assertThat(reindexedPositions()).containsExactly(0, 1, 2);
  }

  /** Posiciones del renumerado: el primer save es la creación y no cuenta. */
  private List<Integer> reindexedPositions() {
    ArgumentCaptor<Role> captor = ArgumentCaptor.forClass(Role.class);
    verify(roleRepositoryPort, org.mockito.Mockito.atLeast(4)).save(captor.capture());
    List<Role> saved = captor.getAllValues();
    return saved.subList(saved.size() - 3, saved.size()).stream().map(Role::position).toList();
  }

  @Test
  void shouldRejectGrantingAdministratorWithoutHavingIt() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    grant(MODERATOR, Permission.MANAGE_ROLES);

    assertThatThrownBy(
            () ->
                service.execute(
                    new CreateRoleCommand(
                        SERVER_ID, "Admin", "#5B6EF5", Set.of(Permission.ADMINISTRATOR)),
                    MODERATOR))
        .isInstanceOf(ServerAccessDeniedException.class)
        .hasMessage(
            "User " + MODERATOR + " lacks the 'administrator' permission in server " + SERVER_ID);

    verify(roleRepositoryPort, never()).save(any());
    verify(rolePermissionRepositoryPort, never()).save(any());
  }

  @Test
  void shouldLetTheOwnerGrantAdministrator() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(roleRepositoryPort.findMaxPositionByServerId(SERVER_ID)).thenReturn(1);
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> withRoleId(invocation.getArgument(0), 42L));
    when(rolePermissionRepositoryPort.save(any(RolePermission.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    RoleWithPermissions result =
        service.execute(
            new CreateRoleCommand(SERVER_ID, "Admin", "#5B6EF5", Set.of(Permission.ADMINISTRATOR)),
            OWNER);

    assertThat(result.permissions()).containsExactly(Permission.ADMINISTRATOR);
  }

  @Test
  void shouldRejectDuplicatedName() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(roleRepositoryPort.existsByServerIdAndNameIgnoreCase(SERVER_ID, "Moderador"))
        .thenReturn(true);

    assertThatThrownBy(
            () ->
                service.execute(
                    new CreateRoleCommand(SERVER_ID, "Moderador", "#5B6EF5", Set.of()), OWNER))
        .isInstanceOf(RoleAlreadyExistsException.class);
  }

  @Test
  void shouldFailWhenServerDoesNotExist() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () ->
                service.execute(
                    new CreateRoleCommand(SERVER_ID, "Moderador", "#5B6EF5", Set.of()), OWNER))
        .isInstanceOf(ServerNotFoundException.class);
  }

  private Server server() {
    Instant now = Instant.now();
    return new Server(SERVER_ID, "server", null, OWNER, null, now, OWNER, now, OWNER, null, null);
  }

  private void grant(String username, Permission... permissions) {
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, username))
        .thenReturn(true);
    // El actor tiene @everyone (línea base) y su propio rol, que va por encima de los que se
    // pueden crear: un rol nuevo nace en la posición 1 y este rol está en la 5.
    when(memberRoleRepositoryPort.findByServerIdAndMemberUsernameAndDeletedAtIsNull(
            SERVER_ID, username))
        .thenReturn(
            List.of(
                MemberRole.assign(SERVER_ID, username, EVERYONE_ROLE_ID, OWNER),
                MemberRole.assign(SERVER_ID, username, ROLE_ID, username)));

    List<Permission> granted = Arrays.asList(permissions);
    // Tras V23 el @everyone basa ver, escribir y conectarse a voz.
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(EVERYONE_ROLE_ID)))
        .thenReturn(
            List.of(
                RolePermission.grant(EVERYONE_ROLE_ID, Permission.VIEW_CHANNELS, OWNER),
                RolePermission.grant(EVERYONE_ROLE_ID, Permission.SEND_MESSAGES, OWNER),
                RolePermission.grant(EVERYONE_ROLE_ID, Permission.ADD_REACTIONS, OWNER),
                RolePermission.grant(EVERYONE_ROLE_ID, Permission.CONNECT, OWNER)));
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(ROLE_ID)))
        .thenReturn(granted.stream().map(p -> RolePermission.grant(ROLE_ID, p, OWNER)).toList());
    // La resolución pide los roles del actor juntos, así que también hay que responder por la
    // lista completa, no solo por cada rol por separado.
    List<RolePermission> combined = new ArrayList<>();
    combined.add(RolePermission.grant(EVERYONE_ROLE_ID, Permission.VIEW_CHANNELS, OWNER));
    combined.add(RolePermission.grant(EVERYONE_ROLE_ID, Permission.SEND_MESSAGES, OWNER));
    combined.add(RolePermission.grant(EVERYONE_ROLE_ID, Permission.ADD_REACTIONS, OWNER));
    combined.add(RolePermission.grant(EVERYONE_ROLE_ID, Permission.CONNECT, OWNER));
    combined.addAll(granted.stream().map(p -> RolePermission.grant(ROLE_ID, p, OWNER)).toList());
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(EVERYONE_ROLE_ID, ROLE_ID)))
        .thenReturn(combined);

    when(roleRepositoryPort.findByServerId(SERVER_ID))
        .thenReturn(List.of(role(EVERYONE_ROLE_ID, "@everyone", 0), role(ROLE_ID, "Moderador", 5)));
  }

  private Role role(Long roleId, String name, int position) {
    Instant now = Instant.now();
    return new Role(
        roleId, SERVER_ID, name, "#5B6EF5", position, now, OWNER, now, OWNER, null, null);
  }

  private static Role withRoleId(Role role, Long roleId) {
    return new Role(
        roleId,
        role.serverId(),
        role.name(),
        role.color(),
        role.position(),
        role.createdAt(),
        role.createdBy(),
        role.updatedAt(),
        role.updatedBy(),
        role.deletedAt(),
        role.deletedBy());
  }
}
