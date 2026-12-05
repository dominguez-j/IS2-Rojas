package com.discordia.server.application.usecase.channel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.usecase.authorization.ChannelPermissionResolver;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.EffectivePermissions;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Server;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class ResolveChannelReadersServiceTest {
  private final UUID serverId = UUID.randomUUID();
  private final UUID channelId = UUID.randomUUID();
  private final Channel channel =
      new Channel(
          channelId,
          serverId,
          null,
          0,
          "test",
          null,
          Channel.ChannelType.TEXT,
          null,
          null,
          null,
          null,
          null,
          null);
  private final Server server = Server.create("test", null, "owner");
  private final ServerRepositoryPort servers = mock(ServerRepositoryPort.class);
  private final ChannelRepositoryPort channels = mock(ChannelRepositoryPort.class);
  private final ServerMemberRepositoryPort members = mock(ServerMemberRepositoryPort.class);
  private final ServerPermissionVerifier serverPermissions = mock(ServerPermissionVerifier.class);
  private final ChannelPermissionResolver channelPermissions =
      mock(ChannelPermissionResolver.class);
  private final ResolveChannelReadersService service =
      new ResolveChannelReadersService(
          servers, channels, members, serverPermissions, channelPermissions);

  @Test
  void advancesOverUnreadableMembersWithoutSkippingNextPage() {
    when(channels.findById(channelId)).thenReturn(Optional.of(channel));
    when(servers.findById(serverId)).thenReturn(Optional.of(server));
    var candidates =
        IntStream.rangeClosed(0, 100).mapToObj(i -> "member-%03d".formatted(i)).toList();
    when(members.findUsernamesAfter(serverId, null, 101)).thenReturn(candidates);
    when(members.findUsernamesAfter(serverId, candidates.get(99), 101))
        .thenReturn(List.of(candidates.getLast()));
    var none = EffectivePermissions.none();
    when(serverPermissions.permissionsOf(eq(server), anyString())).thenReturn(none);
    when(channelPermissions.resolve(eq(channel), eq(none), anyString())).thenReturn(none);
    when(channelPermissions.resolve(channel, none, candidates.getLast()))
        .thenReturn(EffectivePermissions.of(List.of(Permission.VIEW_CHANNELS)));

    var first = service.execute(serverId, channelId, null).orElseThrow();
    assertThat(first.usernames()).isEmpty();
    assertThat(first.nextCursor()).isEqualTo(candidates.get(99));
    var last = service.execute(serverId, channelId, first.nextCursor()).orElseThrow();
    assertThat(last.usernames()).containsExactly(candidates.getLast());
    assertThat(last.nextCursor()).isNull();
  }

  @Test
  void rejectsChannelInAnotherServerBeforeReadingMemberships() {
    when(channels.findById(channelId)).thenReturn(Optional.of(channel));
    assertThat(service.execute(UUID.randomUUID(), channelId, null)).isEmpty();
    verifyNoInteractions(servers, members);
  }
}
