package com.discordia.server.adapter.in.web.controller.channel;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.ChannelController;
import com.discordia.server.adapter.in.web.dto.category.CategoryResponse;
import com.discordia.server.adapter.in.web.dto.channel.AssignCategoryRequest;
import com.discordia.server.adapter.in.web.dto.channel.ChannelResponse;
import com.discordia.server.adapter.in.web.dto.channel.ChannelWithPermissionsResponse;
import com.discordia.server.adapter.in.web.dto.channel.ServerChannelsResponse;
import com.discordia.server.adapter.in.web.mapper.ChannelResponseMapper;
import com.discordia.server.adapter.in.web.mapper.ChannelRolePermissionsOverrideResponseMapper;
import com.discordia.server.application.result.category.ChannelWithPermissions;
import com.discordia.server.application.result.category.ServerChannelLayout;
import com.discordia.server.application.result.category.ServerChannelLayout.CategoryGroup;
import com.discordia.server.application.service.CategoryApplicationService;
import com.discordia.server.application.service.ChannelApplicationService;
import com.discordia.server.application.service.ChannelRolePermissionApplicationService;
import com.discordia.server.domain.model.Category;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.EffectivePermissions;
import com.discordia.server.domain.model.Permission;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ChannelController.class)
class AssignChannelToCategoryControllerTest {

  @Autowired private MockMvc mockMvc;

  private final ObjectMapper objectMapper = new ObjectMapper();

  @MockitoBean private ChannelApplicationService channelApplicationService;

  @MockitoBean private CategoryApplicationService categoryApplicationService;

  @MockitoBean private ChannelRolePermissionApplicationService channelRolePermissionService;

  @MockitoBean private ChannelResponseMapper channelMapper;

  @MockitoBean private ChannelRolePermissionsOverrideResponseMapper channelRolePermissionMapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID CATEGORY_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");

  @Test
  void shouldReturn200WhenChannelAssignedToCategory() throws Exception {
    AssignCategoryRequest request = new AssignCategoryRequest(CATEGORY_ID, null);
    Channel channel = channel(CATEGORY_ID);
    ChannelResponse resp = channelResponse(channel.categoryId());

    when(channelApplicationService.assignChannelToCategory(
            eq(CHANNEL_ID), eq(CATEGORY_ID), any(), anyString()))
        .thenReturn(channel);
    when(channelMapper.toResponse(any(Channel.class))).thenReturn(resp);

    mockMvc
        .perform(
            put("/api/v1/servers/channels/{id}/category", CHANNEL_ID)
                .principal(() -> "mateo")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.categoryId").value(CATEGORY_ID.toString()));
  }

  @Test
  void shouldReturn200WhenChannelMovedToGeneral() throws Exception {
    Channel channel = channel(null);
    ChannelResponse resp = channelResponse(channel.categoryId());

    when(channelApplicationService.assignChannelToCategory(
            eq(CHANNEL_ID), eq(null), any(), anyString()))
        .thenReturn(channel);
    when(channelMapper.toResponse(any(Channel.class))).thenReturn(resp);

    mockMvc
        .perform(
            delete("/api/v1/servers/channels/{id}/category", CHANNEL_ID).principal(() -> "mateo"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.categoryId").doesNotExist());
  }

  @Test
  void shouldReturnGroupedChannels() throws Exception {
    Instant now = Instant.now();
    Category category =
        new Category(CATEGORY_ID, SERVER_ID, "general", 0, now, "mateo", now, "mateo", null, null);
    ServerChannelLayout layout =
        new ServerChannelLayout(
            List.of(new CategoryGroup(category, List.of(visible(channel(CATEGORY_ID))))),
            List.of(visible(channel(null))));

    when(categoryApplicationService.getServerChannelLayout(eq(SERVER_ID), eq("mateo")))
        .thenReturn(layout);
    when(channelMapper.toGroupedResponse(layout))
        .thenReturn(
            new ServerChannelsResponse(
                List.of(
                    new ServerChannelsResponse.CategoryGroupResponse(
                        new CategoryResponse(CATEGORY_ID, SERVER_ID, "general", 0, now.toString()),
                        List.of(response(CATEGORY_ID)))),
                List.of(response(null))));

    mockMvc
        .perform(
            get("/api/v1/servers/{serverId}/channels/grouped", SERVER_ID).principal(() -> "mateo"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.categories[0].category.name").value("general"))
        .andExpect(jsonPath("$.categories[0].channels[0].channel.name").value("general"))
        .andExpect(jsonPath("$.categories[0].channels[0].myPermissions[0]").value("view_channels"))
        .andExpect(jsonPath("$.uncategorized[0].channel.name").value("general"));
  }

  private Channel channel(UUID categoryId) {
    Instant now = Instant.now();
    return new Channel(
        CHANNEL_ID,
        SERVER_ID,
        categoryId,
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
  }

  private ChannelWithPermissions visible(Channel channel) {
    return new ChannelWithPermissions(
        channel, EffectivePermissions.of(List.of(Permission.VIEW_CHANNELS)));
  }

  private ChannelResponse channelResponse(UUID categoryId) {
    return new ChannelResponse(
        CHANNEL_ID,
        SERVER_ID,
        categoryId,
        0,
        "general",
        null,
        Channel.ChannelType.TEXT,
        Instant.now().toString());
  }

  private ChannelWithPermissionsResponse response(UUID categoryId) {
    return new ChannelWithPermissionsResponse(
        channelResponse(categoryId), List.of("view_channels"));
  }
}
