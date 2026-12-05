package com.discordia.server.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.server.adapter.out.persistence.channel.ChannelEntity;
import com.discordia.server.adapter.out.persistence.channel.ChannelMapper;
import com.discordia.server.domain.model.Channel;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class ChannelMapperTest {

  @Autowired private ChannelMapper mapper;

  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final UUID CATEGORY_ID = UUID.fromString("00000000-0000-0000-0000-000000000011");

  @Test
  void shouldMapChannelToChannelEntity() {
    Instant now = Instant.now();
    Channel channel =
        new Channel(
            CHANNEL_ID,
            SERVER_ID,
            CATEGORY_ID,
            0,
            "general",
            null,
            Channel.ChannelType.TEXT,
            now,
            "mateo",
            now,
            "mateo",
            null,
            null);

    ChannelEntity entity = mapper.toEntity(channel);

    assertThat(entity).isNotNull();
    assertThat(entity.getChannelId()).isEqualTo(CHANNEL_ID);
    assertThat(entity.getServerId()).isEqualTo(SERVER_ID);
    assertThat(entity.getCategoryId()).isEqualTo(CATEGORY_ID);
    assertThat(entity.getPosition()).isZero();
    assertThat(entity.getName()).isEqualTo("general");
    assertThat(entity.getTopic()).isNull();
    assertThat(entity.getType()).isEqualTo(Channel.ChannelType.TEXT);
    assertThat(entity.getCreatedAt()).isEqualTo(now);
  }

  @Test
  void shouldMapChannelEntityToChannelDomain() {
    Instant now = Instant.now();
    ChannelEntity entity =
        new ChannelEntity(
            CHANNEL_ID,
            SERVER_ID,
            CATEGORY_ID,
            0,
            "general",
            null,
            Channel.ChannelType.TEXT,
            "mateo",
            now,
            "mateo",
            now,
            null,
            null);

    Channel channel = mapper.toDomain(entity);

    assertThat(channel).isNotNull();
    assertThat(channel.channelId()).isEqualTo(CHANNEL_ID);
    assertThat(channel.serverId()).isEqualTo(SERVER_ID);
    assertThat(channel.categoryId()).isEqualTo(CATEGORY_ID);
    assertThat(channel.name()).isEqualTo("general");
    assertThat(channel.topic()).isNull();
    assertThat(channel.type()).isEqualTo(Channel.ChannelType.TEXT);
    assertThat(channel.createdAt()).isEqualTo(now);
  }
}
