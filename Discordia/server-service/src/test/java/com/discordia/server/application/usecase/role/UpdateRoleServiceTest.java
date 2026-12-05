package com.discordia.server.application.usecase.role;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.role.UpdateRoleCommand;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.role.RoleWithPermissions;
import com.discordia.server.application.service.AuthorizationChangeNotifier;
import com.discordia.server.application.usecase.authorization.MemberHierarchyChecker;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.role.AdministratorSelfRevocationException;
import com.discordia.server.domain.exception.role.EveryoneRoleProtectedException;
import com.discordia.server.domain.exception.role.RoleAlreadyExistsException;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class UpdateRoleServiceTest {

  private RoleRepositoryPort roleRepositoryPort;
  private RolePermissionRepositoryPort rolePermissionRepositoryPort;
  private ServerRepositoryPort serverRepositoryPort;
  private ServerMemberRepositoryPort serverMemberRepositoryPort;
  private MemberRoleRepositoryPort memberRoleRepositoryPort;
  private ModerationAuditLoggerPort audit;
  private UpdateRoleService service;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final String OWNER = "mateo";

  /** Administrador con manage_roles que no es el propietario, para las reglas de jerarquía. */
  private static final String ADMIN = "ana";

  private static final Long ROLE_ID = 7L;

  /** Rol propio del actor en los tests de jerarquía: distinto del rol que se edita. */
  private static final Long ACTOR_ROLE_ID = 8L;

  private static final Long HIGH_ROLE_ID = 12L;

  @BeforeEach
  void setUp() {
    roleRepositoryPort = org.mockito.Mockito.mock(RoleRepositoryPort.class);
    rolePermissionRepositoryPort = org.mockito.Mockito.mock(RolePermissionRepositoryPort.class);
    serverRepositoryPort = org.mockito.Mockito.mock(ServerRepositoryPort.class);
    serverMemberRepositoryPort = org.mockito.Mockito.mock(ServerMemberRepositoryPort.class);
    memberRoleRepositoryPort = org.mockito.Mockito.mock(MemberRoleRepositoryPort.class);
    audit = org.mockito.Mockito.mock(ModerationAuditLoggerPort.class);
    service =
        new UpdateRoleService(
            roleRepositoryPort,
            rolePermissionRepositoryPort,
            memberRoleRepositoryPort,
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
  void shouldRenameRole() {
    stubExistingRole();
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    RoleWithPermissions result =
        service.execute(new UpdateRoleCommand(ROLE_ID, "Moderación", null, null, null), OWNER);

    assertThat(result.role().name()).isEqualTo("Moderación");
    assertThat(result.role().position()).isZero();

    verify(audit)
        .log(
            argThat(
                entry ->
                    entry.serverId().equals(SERVER_ID)
                        && entry.actor().equals(OWNER)
                        && entry.action() == ModerationAction.ROLE_UPDATED
                        && "Moderación".equals(entry.roleName())
                        && entry.target() == null));
  }

  @Test
  void shouldRecolorRole() {
    stubExistingRole();
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    RoleWithPermissions result =
        service.execute(new UpdateRoleCommand(ROLE_ID, null, "#112233", null, null), OWNER);

    assertThat(result.role().color()).isEqualTo("#112233");
    assertThat(result.role().name()).isEqualTo("Moderador");
  }

  @Test
  void shouldAllowKeepingSameNameIgnoringCase() {
    stubExistingRole();
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    RoleWithPermissions result =
        service.execute(new UpdateRoleCommand(ROLE_ID, "moderador", null, null, null), OWNER);

    assertThat(result.role().name()).isEqualTo("moderador");
    verify(roleRepositoryPort, never()).existsByServerIdAndNameIgnoreCase(SERVER_ID, "moderador");
  }

  @Test
  void shouldRejectDuplicatedNameOnRename() {
    stubExistingRole();
    when(roleRepositoryPort.existsByServerIdAndNameIgnoreCase(SERVER_ID, "Admin")).thenReturn(true);

    assertThatThrownBy(
            () -> service.execute(new UpdateRoleCommand(ROLE_ID, "Admin", null, null, null), OWNER))
        .isInstanceOf(RoleAlreadyExistsException.class);
  }

  @Test
  void shouldReorderRolesWhenPositionIsGiven() {
    Role first = role(1L, "Moderador", 0);
    Role second = role(ROLE_ID, "Admin", 1);
    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.of(second));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(roleRepositoryPort.findByServerId(SERVER_ID)).thenReturn(List.of(first, second));
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    RoleWithPermissions result =
        service.execute(new UpdateRoleCommand(ROLE_ID, null, null, 0, null), OWNER);

    assertThat(result.role().roleId()).isEqualTo(ROLE_ID);
    assertThat(result.role().position()).isZero();
    verify(roleRepositoryPort, times(2)).save(any(Role.class));
  }

  @Test
  void shouldClampPositionBeyondSiblings() {
    Role first = role(1L, "Moderador", 0);
    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.of(first));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(roleRepositoryPort.findByServerId(SERVER_ID)).thenReturn(List.of(first));
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    RoleWithPermissions result =
        service.execute(new UpdateRoleCommand(ROLE_ID, null, null, 99, null), OWNER);

    assertThat(result.role().position()).isZero();
  }

  @Test
  void shouldRejectRevokingAdministratorFromYourOwnRole() {
    // ADMIN tiene ESTE rol y el rol tiene administrator: quitárselo dejaría al servidor sin
    // nadie que pueda administrarlo.
    Role existing = role(ROLE_ID, "Admin", 3);
    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.of(existing));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(memberRoleRepositoryPort.findByServerIdAndMemberUsernameAndDeletedAtIsNull(
            SERVER_ID, ADMIN))
        .thenReturn(List.of(MemberRole.assign(SERVER_ID, ADMIN, ROLE_ID, OWNER)));
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, ADMIN)).thenReturn(true);
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(ROLE_ID)))
        .thenReturn(List.of(granted(ROLE_ID, Permission.ADMINISTRATOR)));

    assertThatThrownBy(
            () ->
                service.execute(
                    new UpdateRoleCommand(
                        ROLE_ID, null, null, null, Set.of(Permission.VIEW_CHANNELS)),
                    ADMIN))
        .isInstanceOf(AdministratorSelfRevocationException.class)
        .hasMessage("Cannot remove the 'administrator' permission from your own role");

    verify(rolePermissionRepositoryPort, never()).save(any(RolePermission.class));
  }

  @Test
  void shouldRejectRevokingAdministratorFromAnotherRoleWithOnlyManageRoles() {
    // administrator es asunto del owner y de los administradores en las dos direcciones: un
    // manage_roles no puede sacárselo a otro rol ni entregárselo.
    Role existing = role(ROLE_ID, "Admin", 3);
    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.of(existing));
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    grantManageRolesToActorAt(1);
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(ROLE_ID)))
        .thenReturn(List.of(granted(ROLE_ID, Permission.ADMINISTRATOR)));

    assertThatThrownBy(
            () ->
                service.execute(
                    new UpdateRoleCommand(
                        ROLE_ID, null, null, null, Set.of(Permission.VIEW_CHANNELS)),
                    ADMIN))
        .isInstanceOf(ServerAccessDeniedException.class)
        .hasMessage(
            "User " + ADMIN + " lacks the 'administrator' permission in server " + SERVER_ID);

    verify(rolePermissionRepositoryPort, never()).save(any(RolePermission.class));
  }

  /** Un administrador (no solo el owner) sí puede revocarle administrator a otro rol. */
  @Test
  void shouldAllowRevokingAdministratorFromAnotherRoleWhenTheActorIsAnAdministrator() {
    Role existing = role(ROLE_ID, "Admin", 3);
    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.of(existing));
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    // El actor tiene administrator, de ahí le viene la autorización para tocarlo.
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, ADMIN)).thenReturn(true);
    when(memberRoleRepositoryPort.findByServerIdAndMemberUsernameAndDeletedAtIsNull(
            SERVER_ID, ADMIN))
        .thenReturn(List.of(MemberRole.assign(SERVER_ID, ADMIN, ACTOR_ROLE_ID, OWNER)));
    when(roleRepositoryPort.findById(ACTOR_ROLE_ID))
        .thenReturn(Optional.of(role(ACTOR_ROLE_ID, "Admin", 5)));
    rolesInServer.add(existing);
    when(roleRepositoryPort.findByServerId(SERVER_ID))
        .thenAnswer(
            invocation -> {
              List<Role> roles = new ArrayList<>(rolesInServer);
              roles.add(role(ACTOR_ROLE_ID, "Admin", 5));
              return roles;
            });
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(ACTOR_ROLE_ID)))
        .thenReturn(
            List.of(
                granted(ACTOR_ROLE_ID, Permission.MANAGE_ROLES),
                granted(ACTOR_ROLE_ID, Permission.ADMINISTRATOR),
                granted(ACTOR_ROLE_ID, Permission.VIEW_CHANNELS)));
    when(rolePermissionRepositoryPort.findAnyByRoleId(ROLE_ID))
        .thenReturn(List.of(granted(ROLE_ID, Permission.ADMINISTRATOR)));
    when(rolePermissionRepositoryPort.save(any(RolePermission.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    RoleWithPermissions result =
        service.execute(
            new UpdateRoleCommand(ROLE_ID, null, null, null, Set.of(Permission.VIEW_CHANNELS)),
            ADMIN);

    assertThat(result.permissions()).containsExactly(Permission.VIEW_CHANNELS);
  }

  /** Un conjunto que ya traía administrator y lo conserva no dispara el chequeo. */
  @Test
  void shouldNotGateWhenAdministratorIsKeptUnchanged() {
    Role existing = role(ROLE_ID, "Admin", 3);
    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.of(existing));
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    // El actor va por encima del rol editado: si estuviera por debajo, lo detendría la
    // jerarquía antes de llegar al chequeo de administrator que este test exercise.
    grantManageRolesToActorAt(5);
    rolesInServer.add(existing);
    // Mantener `administrator` en el rol es una operación de administrator: el actor tiene que
    // serlo, y su rol (5) está por encima del editado (3) para poder delegarlo.
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(ACTOR_ROLE_ID)))
        .thenReturn(
            List.of(
                granted(ACTOR_ROLE_ID, Permission.MANAGE_ROLES),
                granted(ACTOR_ROLE_ID, Permission.VIEW_CHANNELS),
                granted(ACTOR_ROLE_ID, Permission.BAN_MEMBERS),
                granted(ACTOR_ROLE_ID, Permission.ADMINISTRATOR)));
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(ROLE_ID)))
        .thenReturn(List.of(granted(ROLE_ID, Permission.ADMINISTRATOR)));
    when(rolePermissionRepositoryPort.findAnyByRoleId(ROLE_ID))
        .thenReturn(List.of(granted(ROLE_ID, Permission.ADMINISTRATOR)));
    when(rolePermissionRepositoryPort.save(any(RolePermission.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    RoleWithPermissions result =
        service.execute(
            new UpdateRoleCommand(
                ROLE_ID,
                null,
                null,
                null,
                Set.of(Permission.ADMINISTRATOR, Permission.BAN_MEMBERS)),
            ADMIN);

    assertThat(result.permissions())
        .containsExactlyInAnyOrder(Permission.ADMINISTRATOR, Permission.BAN_MEMBERS);
  }

  @Test
  void shouldRejectEditingARoleAboveYourOwnEvenWithoutTouchingItsPosition() {
    // La jerarquía limita toda la administración del rol, no solo el reordenamiento: un actor en
    // posición 1 tampoco puede renombrar ni cambiar los permisos del rol que está en 5.
    Role target = role(ROLE_ID, "Admin", 5);
    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.of(target));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    grantManageRolesToActorAt(1);

    assertThatThrownBy(
            () ->
                service.execute(
                    new UpdateRoleCommand(ROLE_ID, "Renombrado", null, null, null), ADMIN))
        .isInstanceOf(RoleHierarchyViolationException.class)
        .hasMessage("Cannot edit a role that is above your own in the hierarchy");

    verify(roleRepositoryPort, never()).save(any(Role.class));
  }

  @Test
  void shouldRejectGrantingAPermissionOnARoleAboveYourOwnEvenWhenTheActorHasIt() {
    // El caso prohibido: el actor tiene el permiso (único rol propio, en 3, con manage_roles y
    // ban_members) pero el rol editado está en 7, por encima. Que el permiso esté en su unión no
    // alcanza para tocar un rol que le queda arriba.
    Role target = role(ROLE_ID, "Admin", 7);
    Role actorRole = role(ACTOR_ROLE_ID, "Moderador", 3);

    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.of(target));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, ADMIN)).thenReturn(true);
    when(memberRoleRepositoryPort.findByServerIdAndMemberUsernameAndDeletedAtIsNull(
            SERVER_ID, ADMIN))
        .thenReturn(List.of(MemberRole.assign(SERVER_ID, ADMIN, ACTOR_ROLE_ID, OWNER)));
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(ACTOR_ROLE_ID)))
        .thenReturn(
            List.of(
                granted(ACTOR_ROLE_ID, Permission.MANAGE_ROLES),
                granted(ACTOR_ROLE_ID, Permission.BAN_MEMBERS)));
    when(roleRepositoryPort.findById(ACTOR_ROLE_ID)).thenReturn(Optional.of(actorRole));

    assertThatThrownBy(
            () ->
                service.execute(
                    new UpdateRoleCommand(
                        ROLE_ID, null, null, null, Set.of(Permission.BAN_MEMBERS)),
                    ADMIN))
        .isInstanceOf(RoleHierarchyViolationException.class)
        .hasMessage("Cannot edit a role that is above your own in the hierarchy");

    verify(rolePermissionRepositoryPort, never()).save(any(RolePermission.class));
  }

  @Test
  void shouldAllowGrantingAPermissionTheActorOnlyHoldsBelowTheTargetRole() {
    // Dos roles del actor: el alto (10) le da manage_roles y pasa la jerarquía, pero el
    // ban_members solo lo trae el bajo (3). El rol editado está en 7, entre los dos: el permiso
    // está en la unión de los roles del actor, así que se puede conceder aunque venga de abajo.
    Role target = role(ROLE_ID, "Admin", 7);
    Role high = role(HIGH_ROLE_ID, "Jefe", 10);
    Role low = role(ACTOR_ROLE_ID, "Moderador", 3);

    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.of(target));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, ADMIN)).thenReturn(true);
    when(memberRoleRepositoryPort.findByServerIdAndMemberUsernameAndDeletedAtIsNull(
            SERVER_ID, ADMIN))
        .thenReturn(
            List.of(
                MemberRole.assign(SERVER_ID, ADMIN, HIGH_ROLE_ID, OWNER),
                MemberRole.assign(SERVER_ID, ADMIN, ACTOR_ROLE_ID, OWNER)));
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(HIGH_ROLE_ID)))
        .thenReturn(List.of(granted(HIGH_ROLE_ID, Permission.MANAGE_ROLES)));
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(ACTOR_ROLE_ID)))
        .thenReturn(
            List.of(
                granted(ACTOR_ROLE_ID, Permission.MANAGE_ROLES),
                granted(ACTOR_ROLE_ID, Permission.BAN_MEMBERS)));
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(HIGH_ROLE_ID, ACTOR_ROLE_ID)))
        .thenReturn(
            List.of(
                granted(HIGH_ROLE_ID, Permission.MANAGE_ROLES),
                granted(ACTOR_ROLE_ID, Permission.MANAGE_ROLES),
                granted(ACTOR_ROLE_ID, Permission.BAN_MEMBERS)));
    when(rolePermissionRepositoryPort.findAnyByRoleId(ROLE_ID)).thenReturn(List.of());
    when(rolePermissionRepositoryPort.save(any(RolePermission.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(roleRepositoryPort.findById(HIGH_ROLE_ID)).thenReturn(Optional.of(high));
    when(roleRepositoryPort.findById(ACTOR_ROLE_ID)).thenReturn(Optional.of(low));
    when(roleRepositoryPort.findByServerId(SERVER_ID)).thenReturn(List.of(low, target, high));

    RoleWithPermissions result =
        service.execute(
            new UpdateRoleCommand(ROLE_ID, null, null, null, Set.of(Permission.BAN_MEMBERS)),
            ADMIN);

    assertThat(result.permissions()).containsExactly(Permission.BAN_MEMBERS);
  }

  @Test
  void shouldRejectGrantingAPermissionThatNoRoleOfTheActorCarries() {
    // manage_channels no está en ninguno de los dos roles del actor: la unión no lo tiene y no hay
    // jerarquía que lo habilite.
    Role target = role(ROLE_ID, "Admin", 7);
    Role high = role(HIGH_ROLE_ID, "Jefe", 10);
    Role low = role(ACTOR_ROLE_ID, "Moderador", 3);

    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.of(target));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, ADMIN)).thenReturn(true);
    when(memberRoleRepositoryPort.findByServerIdAndMemberUsernameAndDeletedAtIsNull(
            SERVER_ID, ADMIN))
        .thenReturn(
            List.of(
                MemberRole.assign(SERVER_ID, ADMIN, HIGH_ROLE_ID, OWNER),
                MemberRole.assign(SERVER_ID, ADMIN, ACTOR_ROLE_ID, OWNER)));
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(HIGH_ROLE_ID, ACTOR_ROLE_ID)))
        .thenReturn(
            List.of(
                granted(HIGH_ROLE_ID, Permission.MANAGE_ROLES),
                granted(ACTOR_ROLE_ID, Permission.MANAGE_ROLES),
                granted(ACTOR_ROLE_ID, Permission.BAN_MEMBERS)));
    when(roleRepositoryPort.findById(HIGH_ROLE_ID)).thenReturn(Optional.of(high));
    when(roleRepositoryPort.findById(ACTOR_ROLE_ID)).thenReturn(Optional.of(low));
    when(roleRepositoryPort.findByServerId(SERVER_ID)).thenReturn(List.of(low, target, high));

    assertThatThrownBy(
            () ->
                service.execute(
                    new UpdateRoleCommand(
                        ROLE_ID, null, null, null, Set.of(Permission.MANAGE_CHANNELS)),
                    ADMIN))
        .isInstanceOf(ServerAccessDeniedException.class)
        .hasMessage(
            "User "
                + ADMIN
                + " cannot grant the 'manage_channels' permission in server "
                + SERVER_ID
                + " because none of their roles carries it");

    verify(rolePermissionRepositoryPort, never()).save(any(RolePermission.class));
  }

  @Test
  void shouldAllowGrantingAPermissionCarriedByARoleAboveTheTarget() {
    // El mismo caso del test anterior, pero ban_members viene del rol de arriba.
    Role target = role(ROLE_ID, "Admin", 7);
    Role high = role(HIGH_ROLE_ID, "Jefe", 10);

    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.of(target));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, ADMIN)).thenReturn(true);
    when(memberRoleRepositoryPort.findByServerIdAndMemberUsernameAndDeletedAtIsNull(
            SERVER_ID, ADMIN))
        .thenReturn(List.of(MemberRole.assign(SERVER_ID, ADMIN, HIGH_ROLE_ID, OWNER)));
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(HIGH_ROLE_ID)))
        .thenReturn(
            List.of(
                granted(HIGH_ROLE_ID, Permission.MANAGE_ROLES),
                granted(HIGH_ROLE_ID, Permission.BAN_MEMBERS)));
    when(rolePermissionRepositoryPort.findAnyByRoleId(ROLE_ID)).thenReturn(List.of());
    when(rolePermissionRepositoryPort.save(any(RolePermission.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(roleRepositoryPort.findById(HIGH_ROLE_ID)).thenReturn(Optional.of(high));
    when(roleRepositoryPort.findByServerId(SERVER_ID)).thenReturn(List.of(target, high));

    RoleWithPermissions result =
        service.execute(
            new UpdateRoleCommand(ROLE_ID, null, null, null, Set.of(Permission.BAN_MEMBERS)),
            ADMIN);

    assertThat(result.permissions()).containsExactly(Permission.BAN_MEMBERS);
  }

  @Test
  void shouldRejectReorderingARoleAboveYourOwn() {
    // ADMIN es Moderador (posición 1) y el rol que intenta mover está en 5, por encima de él.
    Role target = role(ROLE_ID, "Admin", 5);
    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.of(target));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    grantManageRolesToActorAt(1);

    assertThatThrownBy(
            () -> service.execute(new UpdateRoleCommand(ROLE_ID, null, null, 0, null), ADMIN))
        .isInstanceOf(RoleHierarchyViolationException.class)
        .hasMessage("Cannot edit a role that is above your own in the hierarchy");

    verify(roleRepositoryPort, never()).save(any(Role.class));
  }

  @Test
  void shouldAllowReorderingARoleBelowYourOwn() {
    Role target = role(ROLE_ID, "Moderador", 1);
    Role admin = role(ACTOR_ROLE_ID, "Admin", 5);
    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.of(target));
    when(roleRepositoryPort.findById(ACTOR_ROLE_ID)).thenReturn(Optional.of(admin));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, ADMIN)).thenReturn(true);
    when(memberRoleRepositoryPort.findByServerIdAndMemberUsernameAndDeletedAtIsNull(
            SERVER_ID, ADMIN))
        .thenReturn(List.of(MemberRole.assign(SERVER_ID, ADMIN, ACTOR_ROLE_ID, OWNER)));
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(ACTOR_ROLE_ID)))
        .thenReturn(List.of(granted(ACTOR_ROLE_ID, Permission.MANAGE_ROLES)));
    when(roleRepositoryPort.findByServerId(SERVER_ID)).thenReturn(List.of(target, admin));
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(ROLE_ID))).thenReturn(List.of());

    RoleWithPermissions result =
        service.execute(new UpdateRoleCommand(ROLE_ID, null, null, 0, null), ADMIN);

    assertThat(result.role().position()).isZero();
  }

  @Test
  void shouldAllowTheOwnerToReorderAnyRole() {
    // El propietario está por encima de cualquier rol y no se le restringe el reorder.
    Role target = role(ROLE_ID, "Admin", 5);
    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.of(target));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(roleRepositoryPort.findByServerId(SERVER_ID)).thenReturn(List.of(target));
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(ROLE_ID))).thenReturn(List.of());

    RoleWithPermissions result =
        service.execute(new UpdateRoleCommand(ROLE_ID, null, null, 0, null), OWNER);

    assertThat(result.role().position()).isZero();
  }

  @Test
  void shouldRejectNonOwner() {
    stubExistingRole();

    assertThatThrownBy(
            () ->
                service.execute(new UpdateRoleCommand(ROLE_ID, "Admin", null, null, null), "other"))
        .isInstanceOf(ServerAccessDeniedException.class);

    verify(roleRepositoryPort, never()).save(any());
    verify(rolePermissionRepositoryPort, never()).save(any());
  }

  @Test
  void shouldRejectModifyingTheEveryoneRole() {
    when(roleRepositoryPort.findById(ROLE_ID))
        .thenReturn(Optional.of(role(ROLE_ID, Role.EVERYONE_NAME, Role.EVERYONE_POSITION)));

    assertThatThrownBy(
            () -> service.execute(new UpdateRoleCommand(ROLE_ID, "Admin", null, null, null), OWNER))
        .isInstanceOf(EveryoneRoleProtectedException.class);

    verify(roleRepositoryPort, never()).save(any());
  }

  @Test
  void shouldRejectReorderingTheEveryoneRole() {
    when(roleRepositoryPort.findById(ROLE_ID))
        .thenReturn(Optional.of(role(ROLE_ID, Role.EVERYONE_NAME, Role.EVERYONE_POSITION)));

    assertThatThrownBy(
            () -> service.execute(new UpdateRoleCommand(ROLE_ID, null, null, 1, null), OWNER))
        .isInstanceOf(EveryoneRoleProtectedException.class);
  }

  @Test
  void shouldRejectEditingThePermissionsOfTheEveryoneRole() {
    when(roleRepositoryPort.findById(ROLE_ID))
        .thenReturn(Optional.of(role(ROLE_ID, Role.EVERYONE_NAME, Role.EVERYONE_POSITION)));

    assertThatThrownBy(
            () ->
                service.execute(
                    new UpdateRoleCommand(
                        ROLE_ID, null, null, null, Set.of(Permission.VIEW_CHANNELS)),
                    OWNER))
        .isInstanceOf(EveryoneRoleProtectedException.class);

    verify(roleRepositoryPort, never()).save(any());
    verify(rolePermissionRepositoryPort, never()).save(any());
  }

  @Test
  void shouldGrantAndRevokePermissionsWhenTheSetChanges() {
    stubExistingRole();
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(rolePermissionRepositoryPort.findAnyByRoleId(ROLE_ID))
        .thenReturn(List.of(granted(ROLE_ID, Permission.SEND_MESSAGES)));
    when(rolePermissionRepositoryPort.save(any(RolePermission.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    RoleWithPermissions result =
        service.execute(
            new UpdateRoleCommand(ROLE_ID, null, null, null, Set.of(Permission.VIEW_CHANNELS)),
            OWNER);

    assertThat(result.permissions()).containsExactly(Permission.VIEW_CHANNELS);
    verify(rolePermissionRepositoryPort)
        .save(
            argThat(
                permission ->
                    permission.permission() == Permission.VIEW_CHANNELS
                        && permission.isActive()
                        && permission.roleId().equals(ROLE_ID)));
    verify(rolePermissionRepositoryPort)
        .save(
            argThat(
                permission ->
                    permission.permission() == Permission.SEND_MESSAGES && !permission.isActive()));
  }

  @Test
  void shouldReactivateARevokedPermissionInsteadOfInsertingItAgain() {
    stubExistingRole();
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    RolePermission revokedRow = revoked(ROLE_ID, Permission.VIEW_CHANNELS);
    when(rolePermissionRepositoryPort.findAnyByRoleId(ROLE_ID)).thenReturn(List.of(revokedRow));
    when(rolePermissionRepositoryPort.save(any(RolePermission.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    RoleWithPermissions result =
        service.execute(
            new UpdateRoleCommand(ROLE_ID, null, null, null, Set.of(Permission.VIEW_CHANNELS)),
            OWNER);

    assertThat(result.permissions()).containsExactly(Permission.VIEW_CHANNELS);
    // La reactivación conserva la fila original: mismo createdAt, sin fecha de baja.
    verify(rolePermissionRepositoryPort)
        .save(
            argThat(
                permission ->
                    permission.permission() == Permission.VIEW_CHANNELS
                        && permission.isActive()
                        && permission.createdAt().equals(revokedRow.createdAt())));
    verify(rolePermissionRepositoryPort, times(1)).save(any(RolePermission.class));
  }

  @Test
  void shouldRemoveEveryPermissionWhenAnEmptySetIsSent() {
    stubExistingRole();
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(rolePermissionRepositoryPort.findAnyByRoleId(ROLE_ID))
        .thenReturn(List.of(granted(ROLE_ID, Permission.VIEW_CHANNELS)));
    when(rolePermissionRepositoryPort.save(any(RolePermission.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    RoleWithPermissions result =
        service.execute(new UpdateRoleCommand(ROLE_ID, null, null, null, Set.of()), OWNER);

    assertThat(result.permissions()).isEmpty();
    verify(rolePermissionRepositoryPort)
        .save(
            argThat(
                permission ->
                    permission.permission() == Permission.VIEW_CHANNELS && !permission.isActive()));
  }

  @Test
  void shouldKeepTheCurrentPermissionsWhenTheFieldIsAbsent() {
    stubExistingRole();
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(rolePermissionRepositoryPort.findByRoleIdIn(eq(List.of(ROLE_ID))))
        .thenReturn(List.of(granted(ROLE_ID, Permission.BAN_MEMBERS)));

    RoleWithPermissions result =
        service.execute(new UpdateRoleCommand(ROLE_ID, null, null, null, null), OWNER);

    assertThat(result.permissions()).containsExactly(Permission.BAN_MEMBERS);
    verify(rolePermissionRepositoryPort, never()).save(any());
  }

  @Test
  void shouldFailWhenRoleDoesNotExist() {
    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () -> service.execute(new UpdateRoleCommand(ROLE_ID, "Admin", null, null, null), OWNER))
        .isInstanceOf(RoleNotFoundException.class);
  }

  @Test
  void shouldFailWhenRoleIsDeleted() {
    when(roleRepositoryPort.findById(ROLE_ID))
        .thenReturn(Optional.of(role(ROLE_ID, "Moderador", 0).markDeleted(OWNER)));

    assertThatThrownBy(
            () -> service.execute(new UpdateRoleCommand(ROLE_ID, "Admin", null, null, null), OWNER))
        .isInstanceOf(RoleNotFoundException.class);
  }

  @Test
  void shouldRejectMovingYourOwnRoleAboveItsCurrentPosition() {
    // El caso reportado: el rol propio estaba permitido por estar en la misma posición que el
    // del actor, y se lo podía subir por encima de otros para después moderarlos.
    rolesInServer.addAll(
        List.of(role(20L, "@everyone-like", 0), role(21L, "Miembro", 1), role(22L, "Admin", 3)));
    grantManageRolesToActorAt(2);
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));

    assertThatThrownBy(
            () -> service.execute(new UpdateRoleCommand(ACTOR_ROLE_ID, null, null, 3, null), ADMIN))
        .isInstanceOf(RoleHierarchyViolationException.class)
        .hasMessage("Cannot move a role to or above your own highest role in the hierarchy");

    verify(roleRepositoryPort, never()).save(any(Role.class));
  }

  @Test
  void shouldRejectMovingALowerRoleToYourOwnPosition() {
    Role target = role(ROLE_ID, "Miembro", 1);
    rolesInServer.addAll(List.of(role(20L, "@everyone-like", 0), target, role(22L, "Admin", 3)));
    grantManageRolesToActorAt(2);
    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.of(target));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));

    assertThatThrownBy(
            () -> service.execute(new UpdateRoleCommand(ROLE_ID, null, null, 2, null), ADMIN))
        .isInstanceOf(RoleHierarchyViolationException.class);

    verify(roleRepositoryPort, never()).save(any(Role.class));
  }

  @Test
  void shouldAllowMovingYourOwnRoleDown() {
    rolesInServer.addAll(
        List.of(role(20L, "@everyone-like", 0), role(21L, "Miembro", 1), role(22L, "Admin", 3)));
    grantManageRolesToActorAt(2);
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(roleRepositoryPort.save(any(Role.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    RoleWithPermissions result =
        service.execute(new UpdateRoleCommand(ACTOR_ROLE_ID, null, null, 1, null), ADMIN);

    assertThat(result.role().position()).isEqualTo(1);
  }

  /**
   * Autoriza a un actor que no es el propietario: es miembro, tiene {@code manage_roles} y lo
   * obtiene de un rol propio en la posición dada.
   */
  private void grantManageRolesToActorAt(int position) {
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, ADMIN)).thenReturn(true);
    when(memberRoleRepositoryPort.findByServerIdAndMemberUsernameAndDeletedAtIsNull(
            SERVER_ID, ADMIN))
        .thenReturn(List.of(MemberRole.assign(SERVER_ID, ADMIN, ACTOR_ROLE_ID, OWNER)));
    Role actorRole = role(ACTOR_ROLE_ID, "Moderador", position);
    when(roleRepositoryPort.findById(ACTOR_ROLE_ID)).thenReturn(Optional.of(actorRole));
    // La delegación lee las posiciones desde acá, no desde findById.
    when(roleRepositoryPort.findByServerId(SERVER_ID))
        .thenAnswer(
            invocation -> {
              List<Role> roles = new java.util.ArrayList<>(rolesInServer);
              if (roles.stream().noneMatch(r -> r.roleId().equals(ACTOR_ROLE_ID))) {
                roles.add(actorRole);
              }
              return roles;
            });
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(ACTOR_ROLE_ID)))
        .thenReturn(
            List.of(
                granted(ACTOR_ROLE_ID, Permission.MANAGE_ROLES),
                granted(ACTOR_ROLE_ID, Permission.VIEW_CHANNELS),
                granted(ACTOR_ROLE_ID, Permission.BAN_MEMBERS)));
  }

  /** Roles ya presentes en el servidor, que el listado de posiciones tiene que incluir. */
  private final List<Role> rolesInServer = new ArrayList<>();

  private void stubExistingRole() {
    when(roleRepositoryPort.findById(ROLE_ID))
        .thenReturn(Optional.of(role(ROLE_ID, "Moderador", 0)));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
  }

  private Role role(Long id, String name, int position) {
    Instant now = Instant.now();
    return new Role(id, SERVER_ID, name, "#5B6EF5", position, now, OWNER, now, OWNER, null, null);
  }

  private RolePermission granted(Long roleId, Permission permission) {
    return RolePermission.grant(roleId, permission, OWNER);
  }

  private RolePermission revoked(Long roleId, Permission permission) {
    return granted(roleId, permission).revoke(OWNER);
  }

  private Server server() {
    Instant now = Instant.now();
    return new Server(SERVER_ID, "server", null, OWNER, null, now, OWNER, now, OWNER, null, null);
  }
}
