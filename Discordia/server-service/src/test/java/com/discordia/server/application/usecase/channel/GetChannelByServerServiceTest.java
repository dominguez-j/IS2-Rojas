package com.discordia.server.application.usecase.channel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.channel.GetChannelsByServerCommand;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.ChannelRolePermissionRepositoryPort;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.usecase.authorization.ChannelPermissionResolver;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.Channel.ChannelType;
import com.discordia.server.domain.model.ChannelRolePermission;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.RolePermission;
import com.discordia.server.domain.model.Server;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class GetChannelByServerServiceTest {

  @Mock private ChannelRepositoryPort channelRepositoryPort;
  @Mock private ServerRepositoryPort serverRepositoryPort;
  @Mock private ServerMemberRepositoryPort serverMemberRepositoryPort;
  @Mock private MemberRoleRepositoryPort memberRoleRepositoryPort;
  @Mock private RolePermissionRepositoryPort rolePermissionRepositoryPort;
  @Mock private ChannelRolePermissionRepositoryPort channelRolePermissionRepositoryPort;

  private GetChannelsByServerService getChannelsByServerService;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final UUID CATEGORY_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");
  private static final String OWNER = "mateo";
  private static final String MEMBER = "lucia";
  private static final Long EVERYONE_ROLE_ID = 7L;

  @BeforeEach
  void setUp() {
    // Verifier y resolver reales con los puertos mockeados: el filtraje usa exactamente la misma
    // autorización que la ruta interna de Messaging, así el test la cubre de punta a punta.
    ServerPermissionVerifier permissionVerifier =
        new ServerPermissionVerifier(
            serverMemberRepositoryPort,
            memberRoleRepositoryPort,
            rolePermissionRepositoryPort,
            org.mockito.Mockito.mock(ServerMuteRepositoryPort.class),
            serverRepositoryPort,
            Clock.systemUTC());
    ChannelPermissionResolver channelPermissions =
        new ChannelPermissionResolver(
            memberRoleRepositoryPort,
            rolePermissionRepositoryPort,
            channelRolePermissionRepositoryPort);
    getChannelsByServerService =
        new GetChannelsByServerService(
            channelRepositoryPort, serverRepositoryPort, permissionVerifier, channelPermissions);
  }

  @Test
  void shouldReturnChannelsForGivenServer() {
    List<Channel> channels = List.of(channel(UUID.randomUUID(), "general", ChannelType.TEXT));

    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(channelRepositoryPort.findByServerId(SERVER_ID)).thenReturn(channels);

    List<Channel> result =
        getChannelsByServerService.execute(new GetChannelsByServerCommand(SERVER_ID, OWNER));

    assertNotNull(result);
    assertEquals(1, result.size());
    verify(channelRepositoryPort).findByServerId(SERVER_ID);
  }

  @Test
  void shouldReturnAllChannelsToTheOwner() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(channelRepositoryPort.findByServerId(SERVER_ID))
        .thenReturn(
            List.of(
                channel(UUID.randomUUID(), "general", ChannelType.TEXT),
                channel(UUID.randomUUID(), "voz", ChannelType.VOICE)));

    List<Channel> result =
        getChannelsByServerService.execute(new GetChannelsByServerCommand(SERVER_ID, OWNER));

    assertEquals(2, result.size());
  }

  /**
   * El miembro hereda ver canales de @everyone, pero la sobrescritura revocada de ese rol en un
   * canal puntual lo oculta: es el caso que el sidebar no debe pintar.
   */
  @Test
  void shouldHideTheChannelWhoseOverrideRevokesViewChannels() {
    UUID visible = UUID.randomUUID();
    UUID hidden = UUID.randomUUID();
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(channelRepositoryPort.findByServerId(SERVER_ID))
        .thenReturn(
            List.of(
                channel(visible, "general", ChannelType.TEXT),
                channel(hidden, "staff", ChannelType.TEXT)));
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, MEMBER))
        .thenReturn(true);
    when(memberRoleRepositoryPort.findByServerIdAndMemberUsernameAndDeletedAtIsNull(
            SERVER_ID, MEMBER))
        .thenReturn(List.of(MemberRole.assign(SERVER_ID, MEMBER, EVERYONE_ROLE_ID, OWNER)));
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(EVERYONE_ROLE_ID)))
        .thenReturn(
            List.of(RolePermission.grant(EVERYONE_ROLE_ID, Permission.VIEW_CHANNELS, OWNER)));
    when(channelRolePermissionRepositoryPort.findAnyByChannelIdAndRoleId(visible, EVERYONE_ROLE_ID))
        .thenReturn(List.of());
    when(channelRolePermissionRepositoryPort.findAnyByChannelIdAndRoleId(hidden, EVERYONE_ROLE_ID))
        .thenReturn(
            List.of(
                ChannelRolePermission.grant(
                        hidden, EVERYONE_ROLE_ID, Permission.VIEW_CHANNELS, OWNER)
                    .revoke(OWNER)));

    List<Channel> result =
        getChannelsByServerService.execute(new GetChannelsByServerCommand(SERVER_ID, MEMBER));

    assertEquals(List.of(visible), result.stream().map(Channel::channelId).toList());
  }

  /** Un no miembro no ve ningún canal del servidor: antes el listado le salía completo. */
  @Test
  void shouldReturnNothingForANonMember() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(channelRepositoryPort.findByServerId(SERVER_ID))
        .thenReturn(List.of(channel(UUID.randomUUID(), "general", ChannelType.TEXT)));

    List<Channel> result =
        getChannelsByServerService.execute(new GetChannelsByServerCommand(SERVER_ID, "intruso"));

    assertTrue(result.isEmpty());
  }

  /** Sin servidor el listado sigue saliendo vacío (el contrato no cambió a 404). */
  @Test
  void shouldReturnNothingWhenServerDoesNotExist() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.empty());

    List<Channel> result =
        getChannelsByServerService.execute(new GetChannelsByServerCommand(SERVER_ID, OWNER));

    assertTrue(result.isEmpty());
    verify(channelRepositoryPort, never()).findByServerId(SERVER_ID);
  }

  private Channel channel(UUID channelId, String name, ChannelType type) {
    Instant now = Instant.now();
    return new Channel(
        channelId, SERVER_ID, CATEGORY_ID, 0, name, null, type, now, null, now, null, null, null);
  }

  private Server server() {
    Instant now = Instant.now();
    return new Server(SERVER_ID, "server", null, OWNER, null, now, OWNER, now, OWNER, null, null);
  }
}
