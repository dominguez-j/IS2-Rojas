package com.discordia.server.application.usecase.channel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.channel.GetChannelAuthorizationCommand;
import com.discordia.server.application.port.out.BlockedWordRepositoryPort;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.ChannelRolePermissionRepositoryPort;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.result.channel.ChannelAuthorization;
import com.discordia.server.application.usecase.authorization.ChannelPermissionResolver;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.channel.ChannelNotFoundException;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.ChannelRolePermission;
import com.discordia.server.domain.model.EffectivePermissions;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.RolePermission;
import com.discordia.server.domain.model.ServerBlockedWord;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GetChannelAuthorizationServiceTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000300");
  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String USERNAME = "lucia";

  private ChannelRepositoryPort channels;
  private ServerPermissionVerifier permissionVerifier;
  private MemberRoleRepositoryPort memberRoles;
  private RolePermissionRepositoryPort rolePermissions;
  private ChannelRolePermissionRepositoryPort channelRolePermissions;
  private BlockedWordRepositoryPort blockedWords;
  private GetChannelAuthorizationService service;

  @BeforeEach
  void setUp() {
    channels = mock(ChannelRepositoryPort.class);
    permissionVerifier = mock(ServerPermissionVerifier.class);
    memberRoles = mock(MemberRoleRepositoryPort.class);
    rolePermissions = mock(RolePermissionRepositoryPort.class);
    channelRolePermissions = mock(ChannelRolePermissionRepositoryPort.class);
    blockedWords = mock(BlockedWordRepositoryPort.class);
    service =
        new GetChannelAuthorizationService(
            channels,
            permissionVerifier,
            new ChannelPermissionResolver(memberRoles, rolePermissions, channelRolePermissions),
            blockedWords);
  }

  @Test
  void shouldReturnTheChannelAndEffectivePermissions() {
    when(channels.findById(CHANNEL_ID)).thenReturn(Optional.of(channel()));
    when(permissionVerifier.permissionsOf(SERVER_ID, USERNAME))
        .thenReturn(
            EffectivePermissions.of(List.of(Permission.VIEW_CHANNELS, Permission.SEND_MESSAGES)));
    MemberRole memberRole = mock(MemberRole.class);
    when(memberRole.roleId()).thenReturn(7L);
    when(memberRoles.findByServerIdAndMemberUsernameAndDeletedAtIsNull(SERVER_ID, USERNAME))
        .thenReturn(List.of(memberRole));
    RolePermission view = mock(RolePermission.class);
    RolePermission send = mock(RolePermission.class);
    when(view.permission()).thenReturn(Permission.VIEW_CHANNELS);
    when(send.permission()).thenReturn(Permission.SEND_MESSAGES);
    when(rolePermissions.findByRoleIdIn(List.of(7L))).thenReturn(List.of(view, send));
    when(channelRolePermissions.findAnyByChannelIdAndRoleId(CHANNEL_ID, 7L)).thenReturn(List.of());

    ChannelAuthorization authorization =
        service.execute(new GetChannelAuthorizationCommand(CHANNEL_ID, USERNAME));

    assertThat(authorization.channelId()).isEqualTo(CHANNEL_ID);
    assertThat(authorization.serverId()).isEqualTo(SERVER_ID);
    assertThat(authorization.type()).isEqualTo(Channel.ChannelType.TEXT);
    assertThat(authorization.permissions())
        .containsExactlyInAnyOrder(Permission.VIEW_CHANNELS, Permission.SEND_MESSAGES);
  }

  @Test
  void shouldReturnEmptyPermissionsWhenTheUserHasNoRoles() {
    when(channels.findById(CHANNEL_ID)).thenReturn(Optional.of(channel()));
    when(permissionVerifier.permissionsOf(SERVER_ID, USERNAME))
        .thenReturn(EffectivePermissions.none());

    ChannelAuthorization authorization =
        service.execute(new GetChannelAuthorizationCommand(CHANNEL_ID, USERNAME));

    assertThat(authorization.permissions()).isEmpty();
  }

  @Test
  void shouldApplyChannelOverridesInsteadOfTheRoleGlobalPermissions() {
    when(channels.findById(CHANNEL_ID)).thenReturn(Optional.of(channel()));
    when(permissionVerifier.permissionsOf(SERVER_ID, USERNAME))
        .thenReturn(EffectivePermissions.of(List.of(Permission.VIEW_CHANNELS)));
    MemberRole memberRole = mock(MemberRole.class);
    when(memberRole.roleId()).thenReturn(7L);
    when(memberRoles.findByServerIdAndMemberUsernameAndDeletedAtIsNull(SERVER_ID, USERNAME))
        .thenReturn(List.of(memberRole));
    ChannelRolePermission override = mock(ChannelRolePermission.class);
    when(override.isActive()).thenReturn(true);
    when(override.permission()).thenReturn(Permission.SEND_MESSAGES);
    when(channelRolePermissions.findAnyByChannelIdAndRoleId(CHANNEL_ID, 7L))
        .thenReturn(List.of(override));

    ChannelAuthorization authorization =
        service.execute(new GetChannelAuthorizationCommand(CHANNEL_ID, USERNAME));

    assertThat(authorization.permissions()).containsExactly(Permission.SEND_MESSAGES);
  }

  @Test
  void shouldRevokeWhatAnActiveMuteRevokesEvenWithChannelOverrides() {
    when(channels.findById(CHANNEL_ID)).thenReturn(Optional.of(channel()));
    when(permissionVerifier.permissionsOf(SERVER_ID, USERNAME))
        .thenReturn(EffectivePermissions.of(List.of(Permission.VIEW_CHANNELS)));
    when(permissionVerifier.isMuted(SERVER_ID, USERNAME)).thenReturn(true);
    MemberRole memberRole = mock(MemberRole.class);
    when(memberRole.roleId()).thenReturn(7L);
    when(memberRoles.findByServerIdAndMemberUsernameAndDeletedAtIsNull(SERVER_ID, USERNAME))
        .thenReturn(List.of(memberRole));
    ChannelRolePermission viewOverride = mock(ChannelRolePermission.class);
    ChannelRolePermission sendOverride = mock(ChannelRolePermission.class);
    when(viewOverride.isActive()).thenReturn(true);
    when(viewOverride.permission()).thenReturn(Permission.VIEW_CHANNELS);
    when(sendOverride.isActive()).thenReturn(true);
    when(sendOverride.permission()).thenReturn(Permission.SEND_MESSAGES);
    when(channelRolePermissions.findAnyByChannelIdAndRoleId(CHANNEL_ID, 7L))
        .thenReturn(List.of(viewOverride, sendOverride));

    ChannelAuthorization authorization =
        service.execute(new GetChannelAuthorizationCommand(CHANNEL_ID, USERNAME));

    // El override del canal concede view y send, pero el silencio vigente revoca send: es lo
    // que Messaging consulta para autorizar cada envío.
    assertThat(authorization.permissions()).containsExactly(Permission.VIEW_CHANNELS);
  }

  @Test
  void shouldKeepAllPermissionsForAdministrators() {
    when(channels.findById(CHANNEL_ID)).thenReturn(Optional.of(channel()));
    when(permissionVerifier.permissionsOf(SERVER_ID, USERNAME))
        .thenReturn(EffectivePermissions.of(List.of(Permission.ADMINISTRATOR)));

    ChannelAuthorization authorization =
        service.execute(new GetChannelAuthorizationCommand(CHANNEL_ID, USERNAME));

    assertThat(authorization.permissions()).containsExactly(Permission.ADMINISTRATOR);
  }

  @Test
  void shouldFailWithNotFoundWhenTheChannelDoesNotExist() {
    when(channels.findById(CHANNEL_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () -> service.execute(new GetChannelAuthorizationCommand(CHANNEL_ID, USERNAME)))
        .isInstanceOf(ChannelNotFoundException.class)
        .hasMessage("Channel not found with id " + CHANNEL_ID);
  }

  @Test
  void shouldAttachTheServerBlockedWords() {
    when(channels.findById(CHANNEL_ID)).thenReturn(Optional.of(channel()));
    when(permissionVerifier.permissionsOf(SERVER_ID, USERNAME))
        .thenReturn(EffectivePermissions.of(List.of(Permission.VIEW_CHANNELS)));
    when(blockedWords.findByServerId(SERVER_ID))
        .thenReturn(
            List.of(
                ServerBlockedWord.of(SERVER_ID, "Insulto"),
                ServerBlockedWord.of(SERVER_ID, "spam")));

    ChannelAuthorization authorization =
        service.execute(new GetChannelAuthorizationCommand(CHANNEL_ID, USERNAME));

    // Vienen normalizadas (minúsculas) para que Messaging las compare tal cual.
    assertThat(authorization.blockedWords()).containsExactly("insulto", "spam");
  }

  private Channel channel() {
    Instant now = Instant.now();
    return new Channel(
        CHANNEL_ID,
        SERVER_ID,
        null,
        0,
        "general",
        null,
        Channel.ChannelType.TEXT,
        now,
        "owner",
        now,
        "owner",
        null,
        null);
  }
}
