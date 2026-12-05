package com.discordia.server.application.service;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.channel.CreateChannelCommand;
import com.discordia.server.application.port.in.channel.CreateChannelUseCase;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.Channel.ChannelType;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ChannelApplicationServiceTest {

  @Mock private CreateChannelUseCase createChannelUseCase;

  @InjectMocks private ChannelApplicationService channelApplicationService;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID CATEGORY_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");

  @Test
  void shouldCreateChannelSuccessfully() {
    Channel channel =
        new Channel(
            CHANNEL_ID,
            SERVER_ID,
            CATEGORY_ID,
            0,
            "general",
            null,
            ChannelType.TEXT,
            Instant.now(),
            null,
            Instant.now(),
            null,
            null,
            null);
    when(createChannelUseCase.execute(any(CreateChannelCommand.class), anyString()))
        .thenReturn(channel);

    Channel result =
        channelApplicationService.createChannel(
            SERVER_ID, CATEGORY_ID, "general", ChannelType.TEXT, "1");

    assertNotNull(result);
    verify(createChannelUseCase).execute(any(CreateChannelCommand.class), anyString());
  }
}
