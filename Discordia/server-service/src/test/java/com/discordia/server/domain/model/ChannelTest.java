package com.discordia.server.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ChannelTest {

  private static final UUID CATEGORY_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");

  @Test
  void shouldCreateChannelSuccessfully() {
    Instant now = Instant.now();
    UUID channelId = UUID.fromString("00000000-0000-0000-0000-000000000001");
    UUID serverId = UUID.fromString("00000000-0000-0000-0000-000000000100");
    Channel channel =
        new Channel(
            channelId,
            serverId,
            CATEGORY_ID,
            0,
            "general",
            "random",
            Channel.ChannelType.TEXT,
            now,
            null,
            now,
            null,
            null,
            null);

    assertThat(channel.channelId()).isEqualTo(channelId);
    assertThat(channel.serverId()).isEqualTo(serverId);
    assertThat(channel.categoryId()).isEqualTo(CATEGORY_ID);
    assertThat(channel.position()).isZero();
    assertThat(channel.name()).isEqualTo("general");
    assertThat(channel.topic()).isEqualTo("random");
    assertThat(channel.type()).isEqualTo(Channel.ChannelType.TEXT);
    assertThat(channel.createdAt()).isEqualTo(now);
  }
}
