package com.discordia.server.application.usecase.channel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.channel.DeleteChannelCommand;
import com.discordia.server.application.port.out.ChannelDeletionEventPort;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.channel.ChannelNotFoundException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.RolePermission;
import com.discordia.server.domain.model.Server;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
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
class DeleteChannelServiceTest {

  @Mock private ChannelRepositoryPort channelRepositoryPort;
  @Mock private ServerRepositoryPort serverRepositoryPort;
  @Mock private ServerMemberRepositoryPort serverMemberRepositoryPort;
  @Mock private MemberRoleRepositoryPort memberRoleRepositoryPort;
  @Mock private RolePermissionRepositoryPort rolePermissionRepositoryPort;
  @Mock private ChannelDeletionEventPort channelDeletionEventPort;
  @Mock private ModerationAuditLoggerPort audit;

  private DeleteChannelService deleteChannelService;

  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");

  @BeforeEach
  void setUp() {
    deleteChannelService =
        new DeleteChannelService(
            channelRepositoryPort,
            serverRepositoryPort,
            new ServerPermissionVerifier(
                serverMemberRepositoryPort,
                memberRoleRepositoryPort,
                rolePermissionRepositoryPort,
                org.mockito.Mockito.mock(ServerMuteRepositoryPort.class),
                serverRepositoryPort,
                Clock.systemUTC()),
            channelDeletionEventPort,
            audit,
            Clock.fixed(NOW, java.time.ZoneOffset.UTC));
  }

  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final String OWNER = "mateo";
  private static final String MODERATOR = "ana";
  private static final Long ROLE_ID = 7L;

  @Test
  void shouldHardDeleteChannelSuccessfully() {
    DeleteChannelCommand command = new DeleteChannelCommand(CHANNEL_ID, OWNER);

    when(channelRepositoryPort.findById(CHANNEL_ID)).thenReturn(Optional.of(channel()));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));

    assertDoesNotThrow(() -> deleteChannelService.execute(command));
    verify(channelRepositoryPort).deleteById(CHANNEL_ID);
    verify(channelDeletionEventPort).channelDeleted(CHANNEL_ID, SERVER_ID, OWNER);

    ArgumentCaptor<ModerationAuditEntry> auditCaptor =
        ArgumentCaptor.forClass(ModerationAuditEntry.class);
    verify(audit).log(auditCaptor.capture());
    ModerationAuditEntry entry = auditCaptor.getValue();
    assertThat(entry.serverId()).isEqualTo(SERVER_ID);
    assertThat(entry.actor()).isEqualTo(OWNER);
    assertThat(entry.action()).isEqualTo(ModerationAction.CHANNEL_DELETED);
    assertThat(entry.channelId()).isEqualTo(CHANNEL_ID);
    assertThat(entry.createdAt()).isEqualTo(NOW);
  }

  @Test
  void shouldHardDeleteForAMemberWithManageChannels() {
    DeleteChannelCommand command = new DeleteChannelCommand(CHANNEL_ID, MODERATOR);

    when(channelRepositoryPort.findById(CHANNEL_ID)).thenReturn(Optional.of(channel()));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    grant(MODERATOR, Permission.MANAGE_CHANNELS);

    assertDoesNotThrow(() -> deleteChannelService.execute(command));
    verify(channelRepositoryPort).deleteById(CHANNEL_ID);
  }

  @Test
  void shouldRejectAMemberWithoutManageChannels() {
    DeleteChannelCommand command = new DeleteChannelCommand(CHANNEL_ID, MODERATOR);

    when(channelRepositoryPort.findById(CHANNEL_ID)).thenReturn(Optional.of(channel()));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    grant(MODERATOR, Permission.VIEW_CHANNELS);

    assertThrows(ServerAccessDeniedException.class, () -> deleteChannelService.execute(command));
    verify(channelRepositoryPort, never()).deleteById(any());
    verify(channelDeletionEventPort, never()).channelDeleted(any(), any(), any());
  }

  @Test
  void shouldThrowNotFoundWhenChannelDoesNotExist() {
    UUID missingId = UUID.fromString("00000000-0000-0000-0000-000000000099");
    DeleteChannelCommand command = new DeleteChannelCommand(missingId, "requester-1");

    when(channelRepositoryPort.findById(missingId)).thenReturn(Optional.empty());

    assertThrows(ChannelNotFoundException.class, () -> deleteChannelService.execute(command));
    verify(channelRepositoryPort, never()).deleteById(missingId);
  }

  private void grant(String username, Permission... permissions) {
    when(serverMemberRepositoryPort.existsByServerIdAndUsername(SERVER_ID, username))
        .thenReturn(true);
    when(memberRoleRepositoryPort.findByServerIdAndMemberUsernameAndDeletedAtIsNull(
            SERVER_ID, username))
        .thenReturn(List.of(MemberRole.assign(SERVER_ID, username, ROLE_ID, username)));
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(ROLE_ID)))
        .thenReturn(
            Arrays.stream(permissions)
                .map(permission -> RolePermission.grant(ROLE_ID, permission, OWNER))
                .toList());
  }

  private Server server() {
    Instant now = Instant.now();
    return new Server(SERVER_ID, "server", null, OWNER, null, now, OWNER, now, OWNER, null, null);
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
        OWNER,
        now,
        OWNER,
        null,
        null);
  }
}
