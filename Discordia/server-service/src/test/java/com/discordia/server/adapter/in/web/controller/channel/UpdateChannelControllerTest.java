package com.discordia.server.adapter.in.web.controller.channel;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.ChannelController;
import com.discordia.server.adapter.in.web.dto.channel.ChannelResponse;
import com.discordia.server.adapter.in.web.dto.channel.UpdateChannelRequest;
import com.discordia.server.adapter.in.web.mapper.CategoryResponseMapper;
import com.discordia.server.adapter.in.web.mapper.ChannelResponseMapper;
import com.discordia.server.adapter.in.web.mapper.ChannelRolePermissionsOverrideResponseMapper;
import com.discordia.server.application.service.CategoryApplicationService;
import com.discordia.server.application.service.ChannelApplicationService;
import com.discordia.server.application.service.ChannelRolePermissionApplicationService;
import com.discordia.server.domain.exception.channel.ChannelNotFoundException;
import com.discordia.server.domain.model.Channel;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ChannelController.class)
class UpdateChannelControllerTest {

  @Autowired private MockMvc mockMvc;

  private final ObjectMapper objectMapper = new ObjectMapper();

  @MockitoBean private ChannelApplicationService channelApplicationService;

  @MockitoBean private CategoryApplicationService categoryApplicationService;

  @MockitoBean private ChannelRolePermissionApplicationService channelRolePermissionService;

  @MockitoBean private ChannelResponseMapper channelMapper;

  @MockitoBean private ChannelRolePermissionsOverrideResponseMapper channelRolePermissionMapper;

  @MockitoBean private CategoryResponseMapper categoryMapper;

  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final UUID CATEGORY_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");

  @Test
  void shouldReturn200WhenChannelUpdatedSuccessfully() throws Exception {
    UpdateChannelRequest request = new UpdateChannelRequest("general-updated", "new topic", null);

    Channel updatedChannel =
        new Channel(
            CHANNEL_ID,
            SERVER_ID,
            CATEGORY_ID,
            0,
            "general-updated",
            "new topic",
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
            "general-updated",
            "new topic",
            Channel.ChannelType.TEXT,
            Instant.now().toString());

    when(channelApplicationService.updateChannel(
            any(), anyString(), anyString(), any(), anyString()))
        .thenReturn(updatedChannel);
    when(channelMapper.toResponse(any(Channel.class))).thenReturn(responseDto);

    mockMvc
        .perform(
            patch("/api/v1/servers/channels/{id}", CHANNEL_ID)
                .principal(() -> "owner-username")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("general-updated"))
        .andExpect(jsonPath("$.topic").value("new topic"))
        .andExpect(jsonPath("$.channelId").value(CHANNEL_ID.toString()));
  }

  @Test
  void shouldReturn404WhenChannelNotFound() throws Exception {
    UUID missingId = UUID.fromString("00000000-0000-0000-0000-000000000099");
    UpdateChannelRequest request = new UpdateChannelRequest("name", "topic", null);

    when(channelApplicationService.updateChannel(
            any(), anyString(), anyString(), any(), anyString()))
        .thenThrow(new ChannelNotFoundException("Channel not found"));

    mockMvc
        .perform(
            patch("/api/v1/servers/channels/{id}", missingId)
                .principal(() -> "owner-username")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.detail").value("Channel not found"));
  }

  @Test
  void shouldReturn422WhenRequestIsInvalid() throws Exception {
    UpdateChannelRequest request = new UpdateChannelRequest("", "topic", null);

    mockMvc
        .perform(
            patch("/api/v1/servers/channels/{id}", CHANNEL_ID)
                .principal(() -> "owner-username")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isUnprocessableContent());
  }
}
