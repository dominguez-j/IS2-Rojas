package com.discordia.server.application.service;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.event.AuthorizationChangeReason;
import com.discordia.server.application.port.out.AuthorizationChangeEventPort;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.domain.model.Channel;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AuthorizationChangeNotifierTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final UUID CHANNEL_A = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID CHANNEL_B = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final Instant NOW = Instant.parse("2026-11-11T12:00:00Z");

  private final ChannelRepositoryPort channels = mock(ChannelRepositoryPort.class);
  private final AuthorizationChangeEventPort events = mock(AuthorizationChangeEventPort.class);
  private final AuthorizationChangeNotifier notifier =
      new AuthorizationChangeNotifier(channels, events);

  @Test
  void expandsAServerChangeToEveryChannel() {
    when(channels.findByServerId(SERVER_ID))
        .thenReturn(List.of(channel(CHANNEL_A), channel(CHANNEL_B)));

    notifier.serverChanged(SERVER_ID, AuthorizationChangeReason.ROLE_UPDATED);

    verify(events)
        .authorizationChanged(
            SERVER_ID,
            List.of(CHANNEL_A, CHANNEL_B),
            List.of(),
            AuthorizationChangeReason.ROLE_UPDATED);
  }

  @Test
  void scopesAMembershipChangeToTheUser() {
    notifier.userChanged(SERVER_ID, "lucia", AuthorizationChangeReason.MEMBER_KICKED);

    verify(events)
        .authorizationChanged(
            SERVER_ID, List.of(), List.of("lucia"), AuthorizationChangeReason.MEMBER_KICKED);
  }

  @Test
  void scopesAChannelChangeToTheChannel() {
    notifier.channelChanged(
        SERVER_ID, CHANNEL_A, AuthorizationChangeReason.CHANNEL_PERMISSIONS_OVERRIDDEN);

    verify(events)
        .authorizationChanged(
            SERVER_ID,
            List.of(CHANNEL_A),
            List.of(),
            AuthorizationChangeReason.CHANNEL_PERMISSIONS_OVERRIDDEN);
  }

  private Channel channel(UUID channelId) {
    return new Channel(
        channelId,
        SERVER_ID,
        null,
        0,
        "general",
        null,
        Channel.ChannelType.TEXT,
        NOW,
        "owner",
        NOW,
        "owner",
        null,
        null);
  }
}
