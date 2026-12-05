package com.discordia.server.adapter.in.web.controller.channel;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.ChannelController;
import com.discordia.server.adapter.in.web.dto.channel.ChannelResponse;
import com.discordia.server.adapter.in.web.mapper.CategoryResponseMapper;
import com.discordia.server.adapter.in.web.mapper.ChannelResponseMapper;
import com.discordia.server.adapter.in.web.mapper.ChannelRolePermissionsOverrideResponseMapper;
import com.discordia.server.application.service.CategoryApplicationService;
import com.discordia.server.application.service.ChannelApplicationService;
import com.discordia.server.application.service.ChannelRolePermissionApplicationService;
import com.discordia.server.domain.model.Channel;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ChannelController.class)
class GetChannelByServerControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private ChannelApplicationService channelApplicationService;

  @MockitoBean private CategoryApplicationService categoryApplicationService;

  @MockitoBean private ChannelRolePermissionApplicationService channelRolePermissionService;

  @MockitoBean private ChannelResponseMapper channelMapper;

  @MockitoBean private ChannelRolePermissionsOverrideResponseMapper channelRolePermissionMapper;

  @MockitoBean private CategoryResponseMapper categoryMapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID CATEGORY_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");

  @Test
  void shouldReturnListOfChannelsWhenServerExists() throws Exception {
    Channel channel =
        new Channel(
            CHANNEL_ID,
            SERVER_ID,
            CATEGORY_ID,
            0,
            "general",
            "topic",
            Channel.ChannelType.TEXT,
            Instant.now(),
            null,
            Instant.now(),
            null,
            null,
            null);
    ChannelResponse responseDto =
        new ChannelResponse(
            CHANNEL_ID,
            SERVER_ID,
            CATEGORY_ID,
            0,
            "general",
            "topic",
            Channel.ChannelType.TEXT,
            Instant.now().toString());

    when(channelApplicationService.getChannelsByServer(eq(SERVER_ID), eq("mateo")))
        .thenReturn(List.of(channel));
    when(channelMapper.toResponse(any(Channel.class))).thenReturn(responseDto);

    mockMvc
        .perform(get("/api/v1/servers/{serverId}/channels", SERVER_ID).principal(() -> "mateo"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].channelId").value(CHANNEL_ID.toString()))
        .andExpect(jsonPath("$[0].name").value("general"));
  }
}
