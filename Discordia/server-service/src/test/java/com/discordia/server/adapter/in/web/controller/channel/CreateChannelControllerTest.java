package com.discordia.server.adapter.in.web.controller.channel;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.ChannelController;
import com.discordia.server.adapter.in.web.dto.channel.ChannelResponse;
import com.discordia.server.adapter.in.web.dto.channel.CreateChannelRequest;
import com.discordia.server.adapter.in.web.mapper.CategoryResponseMapper;
import com.discordia.server.adapter.in.web.mapper.ChannelResponseMapper;
import com.discordia.server.adapter.in.web.mapper.ChannelRolePermissionsOverrideResponseMapper;
import com.discordia.server.application.service.CategoryApplicationService;
import com.discordia.server.application.service.ChannelApplicationService;
import com.discordia.server.application.service.ChannelRolePermissionApplicationService;
import com.discordia.server.domain.exception.channel.ChannelAlreadyExistsException;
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
class CreateChannelControllerTest {

  @Autowired private MockMvc mockMvc;

  private final ObjectMapper objectMapper = new ObjectMapper();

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
  void shouldReturn201WhenChannelCreatedSuccessfully() throws Exception {
    CreateChannelRequest request =
        new CreateChannelRequest(SERVER_ID, CATEGORY_ID, "general", Channel.ChannelType.TEXT);

    Channel createdChannel =
        new Channel(
            CHANNEL_ID,
            SERVER_ID,
            CATEGORY_ID,
            0,
            "general",
            null,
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
            null,
            Channel.ChannelType.TEXT,
            Instant.now().toString());

    when(channelApplicationService.createChannel(any(), any(), any(), any(), anyString()))
        .thenReturn(createdChannel);
    when(channelMapper.toResponse(any(Channel.class))).thenReturn(responseDto);

    mockMvc
        .perform(
            post("/api/v1/servers/channels")
                .principal(() -> "owner-username")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.name").value("general"))
        .andExpect(jsonPath("$.channelId").value(CHANNEL_ID.toString()));
  }

  @Test
  void shouldReturn409WhenChannelAlreadyExists() throws Exception {
    CreateChannelRequest request =
        new CreateChannelRequest(SERVER_ID, CATEGORY_ID, "general", Channel.ChannelType.TEXT);

    when(channelApplicationService.createChannel(any(), any(), any(), any(), anyString()))
        .thenThrow(new ChannelAlreadyExistsException("Channel already exists"));

    mockMvc
        .perform(
            post("/api/v1/servers/channels")
                .principal(() -> "owner-username")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value("Channel already exists"));
  }

  @Test
  void shouldReturn422WhenRequestIsInvalid() throws Exception {
    CreateChannelRequest request = new CreateChannelRequest(null, null, "", null);

    mockMvc
        .perform(
            post("/api/v1/servers/channels")
                .principal(() -> "owner-username")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isUnprocessableContent());
  }
}
