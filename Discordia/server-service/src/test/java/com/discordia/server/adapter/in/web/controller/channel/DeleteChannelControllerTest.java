package com.discordia.server.adapter.in.web.controller.channel;

import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.ChannelController;
import com.discordia.server.adapter.in.web.mapper.CategoryResponseMapper;
import com.discordia.server.adapter.in.web.mapper.ChannelResponseMapper;
import com.discordia.server.adapter.in.web.mapper.ChannelRolePermissionsOverrideResponseMapper;
import com.discordia.server.application.service.CategoryApplicationService;
import com.discordia.server.application.service.ChannelApplicationService;
import com.discordia.server.application.service.ChannelRolePermissionApplicationService;
import com.discordia.server.domain.exception.channel.ChannelNotFoundException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ChannelController.class)
class DeleteChannelControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private ChannelApplicationService channelApplicationService;

  @MockitoBean private CategoryApplicationService categoryApplicationService;

  @MockitoBean private ChannelRolePermissionApplicationService channelRolePermissionService;

  @MockitoBean private ChannelResponseMapper channelMapper;

  @MockitoBean private ChannelRolePermissionsOverrideResponseMapper channelRolePermissionMapper;

  @MockitoBean private CategoryResponseMapper categoryMapper;

  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

  @Test
  void shouldReturn204WhenChannelDeletedSuccessfully() throws Exception {
    doNothing().when(channelApplicationService).deleteChannel(CHANNEL_ID, "mateo");

    mockMvc
        .perform(delete("/api/v1/servers/channels/{id}", CHANNEL_ID).principal(() -> "mateo"))
        .andExpect(status().isNoContent());
  }

  @Test
  void shouldReturn404WhenChannelDoesNotExist() throws Exception {
    UUID missingId = UUID.fromString("00000000-0000-0000-0000-000000000099");
    doThrow(new ChannelNotFoundException("Channel not found"))
        .when(channelApplicationService)
        .deleteChannel(missingId, "mateo");

    mockMvc
        .perform(delete("/api/v1/servers/channels/{id}", missingId).principal(() -> "mateo"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.detail").value("Channel not found"));
  }
}
