package com.discordia.server.adapter.in.web.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.server.adapter.in.web.dto.channel.ChannelResponse;
import com.discordia.server.adapter.in.web.dto.channel.ChannelWithPermissionsResponse;
import com.discordia.server.adapter.in.web.dto.channel.ServerChannelsResponse;
import com.discordia.server.application.result.category.ChannelWithPermissions;
import com.discordia.server.application.result.category.ServerChannelLayout;
import com.discordia.server.domain.model.Category;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.EffectivePermissions;
import com.discordia.server.domain.model.Permission;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class ChannelResponseMapperTest {

  @Autowired private ChannelResponseMapper mapper;

  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID OTHER_CHANNEL_ID =
      UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final UUID CATEGORY_ID = UUID.fromString("00000000-0000-0000-0000-000000000011");

  @Test
  void shouldMapChannelToResponse() {
    ChannelResponse response = mapper.toResponse(channel(CHANNEL_ID, CATEGORY_ID, "general"));

    assertThat(response).isNotNull();
    assertThat(response.channelId()).isEqualTo(CHANNEL_ID);
    assertThat(response.serverId()).isEqualTo(SERVER_ID);
    assertThat(response.categoryId()).isEqualTo(CATEGORY_ID);
    assertThat(response.position()).isZero();
    assertThat(response.name()).isEqualTo("general");
    assertThat(response.topic()).isNull();
    assertThat(response.type()).isEqualTo(Channel.ChannelType.TEXT);
  }

  @Test
  void shouldMapChannelWithItsViewerPermissions() {
    ChannelWithPermissions domain =
        new ChannelWithPermissions(
            channel(CHANNEL_ID, CATEGORY_ID, "general"),
            EffectivePermissions.of(List.of(Permission.VIEW_CHANNELS, Permission.SEND_MESSAGES)));

    ChannelWithPermissionsResponse response = mapper.toResponse(domain);

    assertThat(response.channel().channelId()).isEqualTo(CHANNEL_ID);
    assertThat(response.channel().name()).isEqualTo("general");
    assertThat(response.myPermissions()).containsExactly("send_messages", "view_channels");
  }

  @Test
  void shouldMapLayoutWithItsCategoriesAndUncategorizedChannels() {
    Instant now = Instant.now();
    Category category =
        new Category(CATEGORY_ID, SERVER_ID, "general", 1, now, "mateo", now, "mateo", null, null);
    ServerChannelLayout layout =
        new ServerChannelLayout(
            List.of(
                new ServerChannelLayout.CategoryGroup(
                    category, List.of(visible(channel(CHANNEL_ID, CATEGORY_ID, "general"))))),
            List.of(visible(channel(OTHER_CHANNEL_ID, null, "random"))));

    ServerChannelsResponse response = mapper.toGroupedResponse(layout);

    assertThat(response).isNotNull();
    assertThat(response.categories()).hasSize(1);
    assertThat(response.categories().getFirst().category().categoryId()).isEqualTo(CATEGORY_ID);
    assertThat(response.categories().getFirst().channels())
        .extracting(ChannelWithPermissionsResponse::myPermissions)
        .satisfiesExactly(permissions -> assertThat(permissions).containsExactly("view_channels"));
    assertThat(response.uncategorized())
        .extracting(ChannelWithPermissionsResponse::channel)
        .extracting(ChannelResponse::channelId)
        .containsExactly(OTHER_CHANNEL_ID);
    assertThat(response.uncategorized().getFirst().channel().categoryId()).isNull();
  }

  private ChannelWithPermissions visible(Channel channel) {
    return new ChannelWithPermissions(
        channel, EffectivePermissions.of(List.of(Permission.VIEW_CHANNELS)));
  }

  private static Channel channel(UUID channelId, UUID categoryId, String name) {
    Instant now = Instant.now();
    return new Channel(
        channelId,
        SERVER_ID,
        categoryId,
        0,
        name,
        null,
        Channel.ChannelType.TEXT,
        now,
        "mateo",
        now,
        "mateo",
        null,
        null);
  }
}
