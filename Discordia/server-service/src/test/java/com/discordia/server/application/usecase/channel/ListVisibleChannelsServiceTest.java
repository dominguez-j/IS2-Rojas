package com.discordia.server.application.usecase.channel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.channel.ListVisibleChannelsCommand;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.ChannelRolePermissionRepositoryPort;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.channel.VisibleChannel;
import com.discordia.server.application.usecase.authorization.ChannelPermissionResolver;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.InvalidUsernameException;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.Channel.ChannelType;
import com.discordia.server.domain.model.ChannelRolePermission;
import com.discordia.server.domain.model.EffectivePermissions;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.RolePermission;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerMember;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ListVisibleChannelsServiceTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000300");
  private static final UUID GENERAL_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID SECRET_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final UUID VOICE_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");
  private static final String USERNAME = "lucia";
  private static final long ROLE_ID = 7L;

  private ServerMemberRepositoryPort members;
  private ServerRepositoryPort servers;
  private ChannelRepositoryPort channels;
  private ServerPermissionVerifier permissionVerifier;
  private MemberRoleRepositoryPort memberRoles;
  private RolePermissionRepositoryPort rolePermissions;
  private ChannelRolePermissionRepositoryPort channelRolePermissions;
  private ListVisibleChannelsService service;

  @BeforeEach
  void setUp() {
    members = mock(ServerMemberRepositoryPort.class);
    servers = mock(ServerRepositoryPort.class);
    channels = mock(ChannelRepositoryPort.class);
    permissionVerifier = mock(ServerPermissionVerifier.class);
    memberRoles = mock(MemberRoleRepositoryPort.class);
    rolePermissions = mock(RolePermissionRepositoryPort.class);
    channelRolePermissions = mock(ChannelRolePermissionRepositoryPort.class);
    service =
        new ListVisibleChannelsService(
            members,
            servers,
            channels,
            permissionVerifier,
            new ChannelPermissionResolver(memberRoles, rolePermissions, channelRolePermissions));
  }

  @Test
  void shouldReturnAnEmptyListWhenTheUserHasNoServers() {
    when(members.findByUsername(USERNAME)).thenReturn(List.of());

    assertThat(service.execute(new ListVisibleChannelsCommand(USERNAME))).isEmpty();
    verifyNoInteractions(servers, channels);
  }

  @Test
  void shouldListTextChannelsTheUserCanViewAndSkipOverriddenAndVoiceChannels() {
    givenMembershipWithChannels(
        channel(GENERAL_ID, ChannelType.TEXT),
        channel(SECRET_ID, ChannelType.TEXT),
        channel(VOICE_ID, ChannelType.VOICE));
    when(permissionVerifier.permissionsOf(server(), USERNAME))
        .thenReturn(EffectivePermissions.of(List.of(Permission.VIEW_CHANNELS)));
    MemberRole memberRole = mock(MemberRole.class);
    when(memberRole.roleId()).thenReturn(ROLE_ID);
    when(memberRoles.findByServerIdAndMemberUsernameAndDeletedAtIsNull(SERVER_ID, USERNAME))
        .thenReturn(List.of(memberRole));
    RolePermission view = mock(RolePermission.class);
    when(view.permission()).thenReturn(Permission.VIEW_CHANNELS);
    when(rolePermissions.findByRoleIdIn(List.of(ROLE_ID))).thenReturn(List.of(view));
    when(channelRolePermissions.findAnyByChannelIdAndRoleId(GENERAL_ID, ROLE_ID))
        .thenReturn(List.of());
    ChannelRolePermission sendOnly = mock(ChannelRolePermission.class);
    when(sendOnly.isActive()).thenReturn(true);
    when(sendOnly.permission()).thenReturn(Permission.SEND_MESSAGES);
    when(channelRolePermissions.findAnyByChannelIdAndRoleId(SECRET_ID, ROLE_ID))
        .thenReturn(List.of(sendOnly));
    when(channelRolePermissions.findAnyByChannelIdAndRoleId(VOICE_ID, ROLE_ID))
        .thenReturn(List.of());

    List<VisibleChannel> visible = service.execute(new ListVisibleChannelsCommand(USERNAME));

    assertThat(visible).containsExactly(new VisibleChannel(GENERAL_ID, SERVER_ID));
  }

  @Test
  void shouldListEveryTextChannelForAdministratorsRegardlessOfOverrides() {
    givenMembershipWithChannels(
        channel(GENERAL_ID, ChannelType.TEXT), channel(SECRET_ID, ChannelType.TEXT));
    when(permissionVerifier.permissionsOf(server(), USERNAME))
        .thenReturn(EffectivePermissions.of(List.of(Permission.ADMINISTRATOR)));

    List<VisibleChannel> visible = service.execute(new ListVisibleChannelsCommand(USERNAME));

    assertThat(visible)
        .containsExactly(
            new VisibleChannel(GENERAL_ID, SERVER_ID), new VisibleChannel(SECRET_ID, SERVER_ID));
    verifyNoInteractions(channelRolePermissions);
  }

  @Test
  void shouldNormalizeTheUsernameBeforeQuerying() {
    when(members.findByUsername(USERNAME)).thenReturn(List.of());

    assertThat(service.execute(new ListVisibleChannelsCommand("  Lucia "))).isEmpty();
  }

  @Test
  void shouldRejectAnInvalidUsername() {
    assertThatThrownBy(() -> service.execute(new ListVisibleChannelsCommand("x")))
        .isInstanceOf(InvalidUsernameException.class);
  }

  private void givenMembershipWithChannels(Channel... serverChannels) {
    ServerMember member = mock(ServerMember.class);
    when(member.serverId()).thenReturn(SERVER_ID);
    when(members.findByUsername(USERNAME)).thenReturn(List.of(member));
    when(servers.findAllActiveByIdIn(List.of(SERVER_ID))).thenReturn(List.of(server()));
    when(channels.findByServerId(SERVER_ID)).thenReturn(List.of(serverChannels));
  }

  private Server server() {
    Instant createdAt = Instant.parse("2026-01-01T00:00:00Z");
    return new Server(
        SERVER_ID, "Orbs", null, "owner", null, createdAt, "owner", createdAt, "owner", null, null);
  }

  private Channel channel(UUID channelId, ChannelType type) {
    Instant now = Instant.now();
    return new Channel(
        channelId, SERVER_ID, null, 0, "canal", null, type, now, "owner", now, "owner", null, null);
  }
}
