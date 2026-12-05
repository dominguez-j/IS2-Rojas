package com.discordia.server.adapter.in.web.controller.channel;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.ChannelController;
import com.discordia.server.adapter.in.web.dto.channel.ChannelRolePermissionsOverrideResponse;
import com.discordia.server.adapter.in.web.dto.channel.OverrideChannelRolePermissionsRequest;
import com.discordia.server.adapter.in.web.mapper.ChannelResponseMapper;
import com.discordia.server.adapter.in.web.mapper.ChannelRolePermissionsOverrideResponseMapper;
import com.discordia.server.application.service.CategoryApplicationService;
import com.discordia.server.application.service.ChannelApplicationService;
import com.discordia.server.application.service.ChannelRolePermissionApplicationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ChannelController.class)
class OverrideChannelRolePermissionsControllerTest {

  @Autowired private MockMvc mockMvc;

  private final ObjectMapper objectMapper = new ObjectMapper();

  @MockitoBean private ChannelApplicationService channelApplicationService;

  @MockitoBean private CategoryApplicationService categoryApplicationService;

  @MockitoBean private ChannelRolePermissionApplicationService channelRolePermissionService;

  @MockitoBean private ChannelResponseMapper channelMapper;

  @MockitoBean private ChannelRolePermissionsOverrideResponseMapper channelRolePermissionMapper;

  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000200");
  private static final Long ROLE_ID = 7L;

  @Test
  void shouldOverrideChannelRolePermissions() throws Exception {
    OverrideChannelRolePermissionsRequest request =
        new OverrideChannelRolePermissionsRequest(
            java.util.List.of("view_channels", "send_messages"));

    ChannelRolePermissionsOverrideResponse responseDto =
        new ChannelRolePermissionsOverrideResponse(
            CHANNEL_ID, ROLE_ID, java.util.List.of("view_channels", "send_messages"));

    when(channelRolePermissionService.overrideChannelRolePermissions(any(), anyString()))
        .thenReturn(null);
    when(channelRolePermissionMapper.toResponse(any(), any(), any())).thenReturn(responseDto);

    mockMvc
        .perform(
            patch(
                    "/api/v1/servers/channels/{channelId}/roles/{roleId}/permissions",
                    CHANNEL_ID,
                    ROLE_ID)
                .principal(() -> "owner-username")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.channelId").value(CHANNEL_ID.toString()))
        .andExpect(jsonPath("$.roleId").value(ROLE_ID))
        .andExpect(jsonPath("$.permissions[0]").value("view_channels"))
        .andExpect(jsonPath("$.permissions[1]").value("send_messages"));
  }

  @Test
  void shouldAcceptAddReactions() throws Exception {
    // add_reactions es un permiso del catálogo: antes la validación lo rechazaba con 422.
    OverrideChannelRolePermissionsRequest request =
        new OverrideChannelRolePermissionsRequest(java.util.List.of("add_reactions"));
    when(channelRolePermissionService.overrideChannelRolePermissions(any(), anyString()))
        .thenReturn(null);
    when(channelRolePermissionMapper.toResponse(any(), any(), any()))
        .thenReturn(
            new ChannelRolePermissionsOverrideResponse(
                CHANNEL_ID, ROLE_ID, java.util.List.of("add_reactions")));

    mockMvc
        .perform(
            patch(
                    "/api/v1/servers/channels/{channelId}/roles/{roleId}/permissions",
                    CHANNEL_ID,
                    ROLE_ID)
                .principal(() -> "owner-username")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isOk());
  }

  @Test
  void shouldGetCurrentChannelRolePermissions() throws Exception {
    ChannelRolePermissionsOverrideResponse responseDto =
        new ChannelRolePermissionsOverrideResponse(
            CHANNEL_ID, ROLE_ID, java.util.List.of("view_channels"));
    when(channelRolePermissionService.overrideChannelRolePermissions(any(), anyString()))
        .thenReturn(null);
    when(channelRolePermissionMapper.toResponse(any(), any(), any())).thenReturn(responseDto);

    mockMvc
        .perform(
            get(
                    "/api/v1/servers/channels/{channelId}/roles/{roleId}/permissions",
                    CHANNEL_ID,
                    ROLE_ID)
                .principal(() -> "owner-username"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.permissions[0]").value("view_channels"));
  }

  @Test
  void shouldRejectInvalidPermissionCode() throws Exception {
    OverrideChannelRolePermissionsRequest request =
        new OverrideChannelRolePermissionsRequest(java.util.List.of("invalid_permission"));

    mockMvc
        .perform(
            patch(
                    "/api/v1/servers/channels/{channelId}/roles/{roleId}/permissions",
                    CHANNEL_ID,
                    ROLE_ID)
                .principal(() -> "owner-username")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isUnprocessableContent());
  }

  @Test
  void shouldAcceptEmptyPermissionsList() throws Exception {
    OverrideChannelRolePermissionsRequest request =
        new OverrideChannelRolePermissionsRequest(java.util.List.of());

    ChannelRolePermissionsOverrideResponse responseDto =
        new ChannelRolePermissionsOverrideResponse(CHANNEL_ID, ROLE_ID, java.util.List.of());

    when(channelRolePermissionService.overrideChannelRolePermissions(any(), anyString()))
        .thenReturn(null);
    when(channelRolePermissionMapper.toResponse(any(), any(), any())).thenReturn(responseDto);

    mockMvc
        .perform(
            patch(
                    "/api/v1/servers/channels/{channelId}/roles/{roleId}/permissions",
                    CHANNEL_ID,
                    ROLE_ID)
                .principal(() -> "owner-username")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.permissions").isEmpty());
  }
}
