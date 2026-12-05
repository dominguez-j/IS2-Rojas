package com.discordia.server.application.usecase.channel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.channel.UpdateChannelCommand;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.ChannelRolePermissionRepositoryPort;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.service.ChannelOrderingService;
import com.discordia.server.application.usecase.authorization.ChannelPermissionResolver;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.channel.ChannelNotFoundException;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.Channel.ChannelType;
import com.discordia.server.domain.model.ChannelRolePermission;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.RolePermission;
import com.discordia.server.domain.model.Server;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UpdateChannelServiceTest {

  @Mock private ChannelRepositoryPort channelRepositoryPort;
  @Mock private ServerRepositoryPort serverRepositoryPort;
  @Mock private ServerMemberRepositoryPort serverMemberRepositoryPort;
  @Mock private MemberRoleRepositoryPort memberRoleRepositoryPort;
  @Mock private RolePermissionRepositoryPort rolePermissionRepositoryPort;
  @Mock private ChannelRolePermissionRepositoryPort channelRolePermissionRepositoryPort;
  @Mock private RoleRepositoryPort roleRepositoryPort;

  private ModerationAuditLoggerPort audit;
  private UpdateChannelService updateChannelService;

  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");

  @BeforeEach
  void setUp() {
    audit = mock(ModerationAuditLoggerPort.class);
    updateChannelService =
        new UpdateChannelService(
            channelRepositoryPort,
            serverRepositoryPort,
            // Orden real con el resolvedor de permisos de canal: el reorder mapea el rango visible
            // que pide el cliente al slot global de la lista completa.
            new ChannelOrderingService(
                channelRepositoryPort,
                new ChannelPermissionResolver(
                    memberRoleRepositoryPort,
                    rolePermissionRepositoryPort,
                    channelRolePermissionRepositoryPort)),
            new ServerPermissionVerifier(
                serverMemberRepositoryPort,
                memberRoleRepositoryPort,
                rolePermissionRepositoryPort,
                org.mockito.Mockito.mock(ServerMuteRepositoryPort.class),
                serverRepositoryPort,
                Clock.systemUTC()),
            audit,
            Clock.fixed(NOW, ZoneOffset.UTC));
  }

  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final UUID CATEGORY_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");
  private static final String OWNER = "mateo";
  private static final String MEMBER = "lucia";
  private static final Long MANAGER_ROLE_ID = 7L;

  @Test
  void shouldUpdateChannelSuccessfully() {
    Channel existingChannel =
        new Channel(
            CHANNEL_ID,
            SERVER_ID,
            CATEGORY_ID,
            0,
            "general",
            "old topic",
            ChannelType.TEXT,
            Instant.now(),
            OWNER,
            Instant.now(),
            OWNER,
            null,
            null);
    Server server =
        new Server(
            SERVER_ID,
            "server",
            null,
            OWNER,
            null,
            Instant.now(),
            OWNER,
            Instant.now(),
            OWNER,
            null,
            null);
    UpdateChannelCommand command =
        new UpdateChannelCommand(CHANNEL_ID, "general-updated", "new topic", null);

    when(channelRepositoryPort.findById(CHANNEL_ID)).thenReturn(Optional.of(existingChannel));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server));
    when(channelRepositoryPort.save(any(Channel.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    Channel result = updateChannelService.execute(command, OWNER);

    assertNotNull(result);
    assertEquals("general-updated", result.name());
    assertEquals("new topic", result.topic());
    verify(channelRepositoryPort).findById(CHANNEL_ID);
    verify(channelRepositoryPort).save(any(Channel.class));

    ArgumentCaptor<ModerationAuditEntry> auditCaptor =
        ArgumentCaptor.forClass(ModerationAuditEntry.class);
    verify(audit).log(auditCaptor.capture());
    ModerationAuditEntry entry = auditCaptor.getValue();
    assertEquals(SERVER_ID, entry.serverId());
    assertEquals(OWNER, entry.actor());
    assertEquals(ModerationAction.CHANNEL_UPDATED, entry.action());
    assertEquals(CHANNEL_ID, entry.channelId());
    assertEquals("general-updated", entry.target());
    assertEquals(NOW, entry.createdAt());
  }

  @Test
  void shouldThrowExceptionWhenChannelNotFound() {
    UUID missingId = UUID.fromString("00000000-0000-0000-0000-000000000099");
    UpdateChannelCommand command = new UpdateChannelCommand(missingId, "name", "topic", null);

    when(channelRepositoryPort.findById(missingId)).thenReturn(Optional.empty());

    assertThrows(
        ChannelNotFoundException.class, () -> updateChannelService.execute(command, OWNER));
    verify(channelRepositoryPort).findById(missingId);
  }

  @Test
  void shouldReorderWithinCategoryForTheOwner() {
    Channel first = channel(UUID.randomUUID(), CATEGORY_ID, 0);
    Channel second = channel(UUID.randomUUID(), CATEGORY_ID, 1);
    when(channelRepositoryPort.findById(CHANNEL_ID))
        .thenReturn(Optional.of(channel(CHANNEL_ID, CATEGORY_ID, 2)));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server(SERVER_ID)));
    when(channelRepositoryPort.findByServerIdAndCategoryId(SERVER_ID, CATEGORY_ID))
        .thenReturn(List.of(first, second, channel(CHANNEL_ID, CATEGORY_ID, 2)));
    when(channelRepositoryPort.save(any(Channel.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    Channel result =
        updateChannelService.execute(new UpdateChannelCommand(CHANNEL_ID, null, null, 1), OWNER);

    assertEquals(1, result.position());
  }

  @Test
  void shouldMapVisibleRankToGlobalSlotWhenSomeSiblingsAreHidden() {
    // En la categoría viven [hidden, visibleA, visibleB, target]; tras quitar el canal a mover,
    // para lucia la lista visible es [visibleA, visibleB] y pedir la posición 1 (su segundo
    // elemento) tiene que insertarlo justo antes de visibleB, que ocupa el slot global 2, y no en
    // el slot 1, que ocuparía hidden.
    UUID hiddenId = UUID.randomUUID();
    Channel hidden = channel(hiddenId, CATEGORY_ID, 0);
    Channel visibleA = channel(UUID.randomUUID(), CATEGORY_ID, 1);
    Channel visibleB = channel(UUID.randomUUID(), CATEGORY_ID, 2);
    Channel target = channel(CHANNEL_ID, CATEGORY_ID, 3);
    when(channelRepositoryPort.findById(CHANNEL_ID)).thenReturn(Optional.of(target));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server(SERVER_ID)));
    when(channelRepositoryPort.findByServerIdAndCategoryId(SERVER_ID, CATEGORY_ID))
        .thenReturn(List.of(hidden, visibleA, visibleB, target));
    when(channelRepositoryPort.save(any(Channel.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, MEMBER))
        .thenReturn(true);
    when(memberRoleRepositoryPort.findByServerIdAndMemberUsernameAndDeletedAtIsNull(
            SERVER_ID, MEMBER))
        .thenReturn(List.of(MemberRole.assign(SERVER_ID, MEMBER, MANAGER_ROLE_ID, OWNER)));
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(MANAGER_ROLE_ID)))
        .thenReturn(
            List.of(
                RolePermission.grant(MANAGER_ROLE_ID, Permission.MANAGE_CHANNELS, OWNER),
                RolePermission.grant(MANAGER_ROLE_ID, Permission.VIEW_CHANNELS, OWNER)));
    when(channelRolePermissionRepositoryPort.findAnyByChannelIdAndRoleId(hiddenId, MANAGER_ROLE_ID))
        .thenReturn(
            List.of(
                ChannelRolePermission.grant(
                        hiddenId, MANAGER_ROLE_ID, Permission.VIEW_CHANNELS, OWNER)
                    .revoke(OWNER)));

    Channel result =
        updateChannelService.execute(new UpdateChannelCommand(CHANNEL_ID, null, null, 1), MEMBER);

    assertEquals(2, result.position());
  }

  private Channel channel(UUID id, UUID categoryId, int position) {
    Instant now = Instant.now();
    return new Channel(
        id,
        SERVER_ID,
        categoryId,
        position,
        "general",
        null,
        ChannelType.TEXT,
        now,
        OWNER,
        now,
        OWNER,
        null,
        null);
  }

  private Server server(UUID serverId) {
    Instant now = Instant.now();
    return new Server(serverId, "server", null, OWNER, null, now, OWNER, now, OWNER, null, null);
  }
}
