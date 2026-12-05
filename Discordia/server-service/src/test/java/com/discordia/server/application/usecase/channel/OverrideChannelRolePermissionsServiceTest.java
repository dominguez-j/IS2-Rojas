package com.discordia.server.application.usecase.channel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.channel.OverrideChannelRolePermissionsCommand;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.ChannelRolePermissionRepositoryPort;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.channel.ChannelRolePermissionsOverride;
import com.discordia.server.application.service.AuthorizationChangeNotifier;
import com.discordia.server.application.usecase.authorization.MemberHierarchyChecker;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.channel.ChannelNotFoundException;
import com.discordia.server.domain.exception.role.RoleHierarchyViolationException;
import com.discordia.server.domain.exception.role.RoleNotFoundException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.ChannelRolePermission;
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
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class OverrideChannelRolePermissionsServiceTest {

  private ChannelRepositoryPort channelRepositoryPort;
  private RoleRepositoryPort roleRepositoryPort;
  private ChannelRolePermissionRepositoryPort channelRolePermissionRepositoryPort;
  private ServerRepositoryPort serverRepositoryPort;
  private ServerMemberRepositoryPort serverMemberRepositoryPort;
  private MemberRoleRepositoryPort memberRoleRepositoryPort;
  private RolePermissionRepositoryPort rolePermissionRepositoryPort;
  private ModerationAuditLoggerPort audit;
  private OverrideChannelRolePermissionsService service;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000200");
  private static final String OWNER = "mateo";
  private static final String MODERATOR = "nadia";
  private static final Long ROLE_ID = 7L;
  private static final Long MODERATOR_ROLE_ID = 9L;
  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");

  @BeforeEach
  void setUp() {
    channelRepositoryPort = org.mockito.Mockito.mock(ChannelRepositoryPort.class);
    roleRepositoryPort = org.mockito.Mockito.mock(RoleRepositoryPort.class);
    channelRolePermissionRepositoryPort =
        org.mockito.Mockito.mock(ChannelRolePermissionRepositoryPort.class);
    serverRepositoryPort = org.mockito.Mockito.mock(ServerRepositoryPort.class);
    serverMemberRepositoryPort = org.mockito.Mockito.mock(ServerMemberRepositoryPort.class);
    memberRoleRepositoryPort = org.mockito.Mockito.mock(MemberRoleRepositoryPort.class);
    rolePermissionRepositoryPort = org.mockito.Mockito.mock(RolePermissionRepositoryPort.class);
    audit = org.mockito.Mockito.mock(ModerationAuditLoggerPort.class);
    service =
        new OverrideChannelRolePermissionsService(
            channelRepositoryPort,
            roleRepositoryPort,
            channelRolePermissionRepositoryPort,
            rolePermissionRepositoryPort,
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
            Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void shouldOverrideChannelRolePermissions() {
    stubExistingChannelAndRole();
    when(channelRolePermissionRepositoryPort.findAnyByChannelIdAndRoleId(CHANNEL_ID, ROLE_ID))
        .thenReturn(List.of());
    when(channelRolePermissionRepositoryPort.save(any(ChannelRolePermission.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    ChannelRolePermissionsOverride result =
        service.execute(
            new OverrideChannelRolePermissionsCommand(
                CHANNEL_ID, ROLE_ID, Set.of(Permission.VIEW_CHANNELS, Permission.SEND_MESSAGES)),
            OWNER);

    assertThat(result.permissions())
        .containsExactly(Permission.VIEW_CHANNELS, Permission.SEND_MESSAGES);
    verify(channelRolePermissionRepositoryPort, times(2)).save(any(ChannelRolePermission.class));

    org.mockito.ArgumentCaptor<ModerationAuditEntry> auditCaptor =
        org.mockito.ArgumentCaptor.forClass(ModerationAuditEntry.class);
    verify(audit).log(auditCaptor.capture());
    ModerationAuditEntry entry = auditCaptor.getValue();
    assertThat(entry.serverId()).isEqualTo(SERVER_ID);
    assertThat(entry.actor()).isEqualTo(OWNER);
    assertThat(entry.action()).isEqualTo(ModerationAction.CHANNEL_PERMISSIONS_OVERRIDDEN);
    assertThat(entry.channelId()).isEqualTo(CHANNEL_ID);
    assertThat(entry.target()).isEqualTo("general");
    assertThat(entry.roleName()).isEqualTo("Moderadores");
    assertThat(entry.createdAt()).isEqualTo(NOW);
  }

  @Test
  void shouldRevokeAllPermissionsWhenEmptySetIsSent() {
    stubExistingChannelAndRole();
    ChannelRolePermission existing =
        ChannelRolePermission.grant(CHANNEL_ID, ROLE_ID, Permission.VIEW_CHANNELS, OWNER);
    when(channelRolePermissionRepositoryPort.findAnyByChannelIdAndRoleId(CHANNEL_ID, ROLE_ID))
        .thenReturn(List.of(existing));
    when(channelRolePermissionRepositoryPort.save(any(ChannelRolePermission.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    ChannelRolePermissionsOverride result =
        service.execute(
            new OverrideChannelRolePermissionsCommand(CHANNEL_ID, ROLE_ID, Set.of()), OWNER);

    assertThat(result.permissions()).isEmpty();
    verify(channelRolePermissionRepositoryPort)
        .save(
            argThat(
                permission ->
                    permission.permission() == Permission.VIEW_CHANNELS && !permission.isActive()));
  }

  @Test
  void shouldKeepCurrentPermissionsWhenNullIsSent() {
    stubExistingChannelAndRole();
    ChannelRolePermission existing =
        ChannelRolePermission.grant(CHANNEL_ID, ROLE_ID, Permission.VIEW_CHANNELS, OWNER);
    when(channelRolePermissionRepositoryPort.findAnyByChannelIdAndRoleId(CHANNEL_ID, ROLE_ID))
        .thenReturn(List.of(existing));

    ChannelRolePermissionsOverride result =
        service.execute(
            new OverrideChannelRolePermissionsCommand(CHANNEL_ID, ROLE_ID, null), OWNER);

    assertThat(result.permissions()).containsExactly(Permission.VIEW_CHANNELS);
    verify(channelRolePermissionRepositoryPort, never()).save(any());
    verify(audit, never()).log(any(ModerationAuditEntry.class));
  }

  /**
   * Sin sobrescritura en el canal, el GET devuelve los permisos que el rol ya tiene en el servidor:
   * es el estado inicial del editor. Devolver vacío haría que la primera edición pidiera guardar un
   * conjunto distinto del que el rol realmente tiene acá.
   */
  @Test
  void shouldInheritServerPermissionsWhenTheChannelHasNoOverride() {
    stubExistingChannelAndRole();
    when(channelRolePermissionRepositoryPort.findAnyByChannelIdAndRoleId(CHANNEL_ID, ROLE_ID))
        .thenReturn(List.of());
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(ROLE_ID)))
        .thenReturn(
            List.of(
                RolePermission.grant(ROLE_ID, Permission.VIEW_CHANNELS, OWNER),
                RolePermission.grant(ROLE_ID, Permission.SEND_MESSAGES, OWNER)));

    ChannelRolePermissionsOverride result =
        service.execute(
            new OverrideChannelRolePermissionsCommand(CHANNEL_ID, ROLE_ID, null), OWNER);

    assertThat(result.permissions())
        .containsExactly(Permission.VIEW_CHANNELS, Permission.SEND_MESSAGES);
    verify(channelRolePermissionRepositoryPort, never()).save(any());
  }

  /**
   * La fila-marcador revocada es la sobrescritura "denegar todo": aunque el rol tenga permisos en
   * el servidor, en este canal no hereda nada. Así se distingue de la ausencia de sobrescritura.
   */
  @Test
  void shouldReturnNoPermissionsWhenTheOverrideDeniesEverything() {
    stubExistingChannelAndRole();
    ChannelRolePermission revoked =
        ChannelRolePermission.grant(CHANNEL_ID, ROLE_ID, Permission.VIEW_CHANNELS, OWNER)
            .revoke(OWNER);
    when(channelRolePermissionRepositoryPort.findAnyByChannelIdAndRoleId(CHANNEL_ID, ROLE_ID))
        .thenReturn(List.of(revoked));
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(ROLE_ID)))
        .thenReturn(List.of(RolePermission.grant(ROLE_ID, Permission.VIEW_CHANNELS, OWNER)));

    ChannelRolePermissionsOverride result =
        service.execute(
            new OverrideChannelRolePermissionsCommand(CHANNEL_ID, ROLE_ID, null), OWNER);

    assertThat(result.permissions()).isEmpty();
    verify(channelRolePermissionRepositoryPort, never()).save(any());
  }

  @Test
  void shouldReactivateARevokedPermissionInsteadOfInsertingItAgain() {
    stubExistingChannelAndRole();
    ChannelRolePermission revoked =
        ChannelRolePermission.grant(CHANNEL_ID, ROLE_ID, Permission.VIEW_CHANNELS, OWNER)
            .revoke(OWNER);
    when(channelRolePermissionRepositoryPort.findAnyByChannelIdAndRoleId(CHANNEL_ID, ROLE_ID))
        .thenReturn(List.of(revoked));
    when(channelRolePermissionRepositoryPort.save(any(ChannelRolePermission.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    ChannelRolePermissionsOverride result =
        service.execute(
            new OverrideChannelRolePermissionsCommand(
                CHANNEL_ID, ROLE_ID, Set.of(Permission.VIEW_CHANNELS)),
            OWNER);

    assertThat(result.permissions()).containsExactly(Permission.VIEW_CHANNELS);
    verify(channelRolePermissionRepositoryPort)
        .save(
            argThat(
                permission ->
                    permission.permission() == Permission.VIEW_CHANNELS
                        && permission.isActive()
                        && permission.createdAt().equals(revoked.createdAt())));
    verify(channelRolePermissionRepositoryPort, times(1)).save(any(ChannelRolePermission.class));
  }

  /**
   * El catálogo del canal acepta `administrator`. Sin este control, un manage_roles podría
   * escribirlo por acá y esquivar el gate que sí aplica la ruta de roles del servidor.
   */
  @Test
  void shouldRejectWritingAdministratorWithOnlyManageRoles() {
    stubExistingChannelAndRole();
    grantManageRolesToModerator();
    when(channelRolePermissionRepositoryPort.findAnyByChannelIdAndRoleId(CHANNEL_ID, ROLE_ID))
        .thenReturn(List.of());

    assertThatThrownBy(
            () ->
                service.execute(
                    new OverrideChannelRolePermissionsCommand(
                        CHANNEL_ID, ROLE_ID, Set.of(Permission.ADMINISTRATOR)),
                    MODERATOR))
        .isInstanceOf(ServerAccessDeniedException.class)
        .hasMessage(
            "User " + MODERATOR + " lacks the 'administrator' permission in server " + SERVER_ID);

    verify(channelRolePermissionRepositoryPort, never()).save(any());
  }

  /** El propietario sí puede: pasa por el atajo de owner de require(). */
  @Test
  void shouldAllowWritingAdministratorAsOwner() {
    stubExistingChannelAndRole();
    when(channelRolePermissionRepositoryPort.findAnyByChannelIdAndRoleId(CHANNEL_ID, ROLE_ID))
        .thenReturn(List.of());
    when(channelRolePermissionRepositoryPort.save(any(ChannelRolePermission.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    ChannelRolePermissionsOverride result =
        service.execute(
            new OverrideChannelRolePermissionsCommand(
                CHANNEL_ID, ROLE_ID, Set.of(Permission.ADMINISTRATOR)),
            OWNER);

    assertThat(result.permissions()).containsExactly(Permission.ADMINISTRATOR);
  }

  /**
   * Misma regla que la ruta de roles del servidor: se puede escribir en un canal lo que el actor
   * tiene, no cualquier permiso del catálogo.
   */
  @Test
  void shouldAllowManageRolesToOverrideThePermissionsTheActorHas() {
    stubExistingChannelAndRole();
    grantPermissionsToModerator(
        Permission.MANAGE_ROLES, Permission.VIEW_CHANNELS, Permission.BAN_MEMBERS);
    when(channelRolePermissionRepositoryPort.findAnyByChannelIdAndRoleId(CHANNEL_ID, ROLE_ID))
        .thenReturn(List.of());
    when(channelRolePermissionRepositoryPort.save(any(ChannelRolePermission.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    ChannelRolePermissionsOverride result =
        service.execute(
            new OverrideChannelRolePermissionsCommand(
                CHANNEL_ID, ROLE_ID, Set.of(Permission.VIEW_CHANNELS, Permission.BAN_MEMBERS)),
            MODERATOR);

    assertThat(result.permissions())
        .containsExactly(Permission.VIEW_CHANNELS, Permission.BAN_MEMBERS);
  }

  @Test
  void shouldRejectOverridingWithAPermissionNoRoleOfTheActorCarries() {
    stubExistingChannelAndRole();
    grantPermissionsToModerator(Permission.MANAGE_ROLES, Permission.VIEW_CHANNELS);
    when(channelRolePermissionRepositoryPort.findAnyByChannelIdAndRoleId(CHANNEL_ID, ROLE_ID))
        .thenReturn(List.of());

    assertThatThrownBy(
            () ->
                service.execute(
                    new OverrideChannelRolePermissionsCommand(
                        CHANNEL_ID, ROLE_ID, Set.of(Permission.MANAGE_CHANNELS)),
                    MODERATOR))
        .isInstanceOf(ServerAccessDeniedException.class)
        .hasMessage(
            "User "
                + MODERATOR
                + " cannot grant the 'manage_channels' permission in server "
                + SERVER_ID
                + " because none of their roles carries it");

    verify(channelRolePermissionRepositoryPort, never()).save(any());
  }

  /** La sobrescritura tampoco esquiva la jerarquía: el rol tiene que estar al alcance del actor. */
  @Test
  void shouldRejectOverridingARoleAboveYourOwn() {
    stubExistingChannelAndRole();
    // El rol del canal está en 5 y el de la moderadora en 3: la toca por encima.
    when(roleRepositoryPort.findById(ROLE_ID))
        .thenReturn(Optional.of(role(ROLE_ID, "Moderadores", 5)));
    grantPermissionsToModerator(Permission.MANAGE_ROLES, Permission.VIEW_CHANNELS);
    when(channelRolePermissionRepositoryPort.findAnyByChannelIdAndRoleId(CHANNEL_ID, ROLE_ID))
        .thenReturn(List.of());

    assertThatThrownBy(
            () ->
                service.execute(
                    new OverrideChannelRolePermissionsCommand(
                        CHANNEL_ID, ROLE_ID, Set.of(Permission.VIEW_CHANNELS)),
                    MODERATOR))
        .isInstanceOf(RoleHierarchyViolationException.class)
        .hasMessage("Cannot edit a role that is above your own in the hierarchy");

    verify(channelRolePermissionRepositoryPort, never()).save(any());
  }

  @Test
  void shouldRejectNonOwner() {
    stubExistingChannelAndRole();

    assertThatThrownBy(
            () ->
                service.execute(
                    new OverrideChannelRolePermissionsCommand(
                        CHANNEL_ID, ROLE_ID, Set.of(Permission.VIEW_CHANNELS)),
                    "other"))
        .isInstanceOf(ServerAccessDeniedException.class);

    verify(channelRolePermissionRepositoryPort, never()).save(any());
  }

  @Test
  void shouldFailWhenChannelDoesNotExist() {
    when(channelRepositoryPort.findById(CHANNEL_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () ->
                service.execute(
                    new OverrideChannelRolePermissionsCommand(
                        CHANNEL_ID, ROLE_ID, Set.of(Permission.VIEW_CHANNELS)),
                    OWNER))
        .isInstanceOf(ChannelNotFoundException.class);
  }

  @Test
  void shouldFailWhenRoleDoesNotExist() {
    stubExistingChannel();
    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () ->
                service.execute(
                    new OverrideChannelRolePermissionsCommand(
                        CHANNEL_ID, ROLE_ID, Set.of(Permission.VIEW_CHANNELS)),
                    OWNER))
        .isInstanceOf(RoleNotFoundException.class);
  }

  @Test
  void shouldFailWhenRoleBelongsToDifferentServer() {
    stubExistingChannel();
    Role roleFromOtherServer =
        new Role(
            ROLE_ID,
            UUID.fromString("00000000-0000-0000-0000-000000000999"),
            "OtroRol",
            "#5B6EF5",
            0,
            Instant.now(),
            OWNER,
            Instant.now(),
            OWNER,
            null,
            null);
    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.of(roleFromOtherServer));

    assertThatThrownBy(
            () ->
                service.execute(
                    new OverrideChannelRolePermissionsCommand(
                        CHANNEL_ID, ROLE_ID, Set.of(Permission.VIEW_CHANNELS)),
                    OWNER))
        .isInstanceOf(RoleNotFoundException.class);
  }

  /** Moderadora con su propio rol en la posición 3, que queda por debajo del rol editado (1). */
  private void grantManageRolesToModerator() {
    grantPermissionsToModerator(Permission.MANAGE_ROLES);
  }

  private void grantPermissionsToModerator(Permission... permissions) {
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, MODERATOR))
        .thenReturn(true);
    when(memberRoleRepositoryPort.findByServerIdAndMemberUsernameAndDeletedAtIsNull(
            SERVER_ID, MODERATOR))
        .thenReturn(List.of(MemberRole.assign(SERVER_ID, MODERATOR, MODERATOR_ROLE_ID, OWNER)));
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(MODERATOR_ROLE_ID)))
        .thenReturn(
            Arrays.stream(permissions)
                .map(permission -> RolePermission.grant(MODERATOR_ROLE_ID, permission, OWNER))
                .toList());
    // La jerarquía lee la posición del rol del actor desde acá, no desde findById.
    when(roleRepositoryPort.findById(MODERATOR_ROLE_ID))
        .thenReturn(Optional.of(role(MODERATOR_ROLE_ID, "Jefa", 3)));
  }

  private void stubExistingChannelAndRole() {
    stubExistingChannel();
    when(roleRepositoryPort.findById(ROLE_ID))
        .thenReturn(Optional.of(role(ROLE_ID, "Moderadores", 1)));
  }

  private void stubExistingChannel() {
    when(channelRepositoryPort.findById(CHANNEL_ID))
        .thenReturn(Optional.of(channel(CHANNEL_ID, "general")));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
  }

  private Channel channel(UUID channelId, String name) {
    Instant now = Instant.now();
    return new Channel(
        channelId,
        SERVER_ID,
        null,
        0,
        name,
        null,
        Channel.ChannelType.TEXT,
        now,
        OWNER,
        now,
        OWNER,
        null,
        null);
  }

  private Role role(Long id, String name, int position) {
    Instant now = Instant.now();
    return new Role(id, SERVER_ID, name, "#5B6EF5", position, now, OWNER, now, OWNER, null, null);
  }

  private Server server() {
    Instant now = Instant.now();
    return new Server(SERVER_ID, "server", null, OWNER, null, now, OWNER, now, OWNER, null, null);
  }
}
