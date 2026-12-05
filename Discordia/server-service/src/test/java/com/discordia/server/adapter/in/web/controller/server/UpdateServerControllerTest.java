package com.discordia.server.adapter.in.web.controller.server;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.ServerController;
import com.discordia.server.adapter.in.web.dto.server.ServerResponse;
import com.discordia.server.adapter.in.web.dto.server.UpdateServerRequest;
import com.discordia.server.adapter.in.web.mapper.ServerResponseMapper;
import com.discordia.server.application.service.ServerApplicationService;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.Server;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ServerController.class)
class UpdateServerControllerTest {

  @Autowired private MockMvc mockMvc;

  private final ObjectMapper objectMapper = new ObjectMapper();

  @MockitoBean private ServerApplicationService serverApplicationService;

  @MockitoBean private ServerResponseMapper mapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String OWNER_USERNAME = "owner-username";

  @Test
  void shouldReturn200WhenServerUpdated() throws Exception {
    UpdateServerRequest request = new UpdateServerRequest("New name", null, null);
    Instant now = Instant.now();
    Server updated =
        new Server(
            SERVER_ID,
            "New name",
            "Old description",
            OWNER_USERNAME,
            null,
            now,
            OWNER_USERNAME,
            now,
            OWNER_USERNAME,
            null,
            null);
    ServerResponse response =
        new ServerResponse(
            SERVER_ID, "New name", "Old description", OWNER_USERNAME, null, now, now);

    when(serverApplicationService.updateServer(
            eq(SERVER_ID), eq("New name"), eq(null), eq(null), eq(OWNER_USERNAME)))
        .thenReturn(updated);
    when(mapper.toResponse(any(Server.class))).thenReturn(response);

    mockMvc
        .perform(
            patch("/api/v1/servers/" + SERVER_ID)
                .principal(() -> "owner-username")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.serverId").value(SERVER_ID.toString()))
        .andExpect(jsonPath("$.name").value("New name"))
        .andExpect(jsonPath("$.description").value("Old description"));
  }

  @Test
  void shouldReturn404WhenServerNotFound() throws Exception {
    UpdateServerRequest request = new UpdateServerRequest("New name", null, null);
    UUID missingId = UUID.fromString("00000000-0000-0000-0000-000000000999");

    when(serverApplicationService.updateServer(eq(missingId), any(), any(), any(), any()))
        .thenThrow(new ServerNotFoundException("Server not found with id " + missingId));

    mockMvc
        .perform(
            patch("/api/v1/servers/" + missingId)
                .principal(() -> "owner-username")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.detail").value("Server not found with id " + missingId));
  }

  @Test
  void shouldReturn403WhenRequesterIsNotOwner() throws Exception {
    UpdateServerRequest request = new UpdateServerRequest("New name", null, null);

    when(serverApplicationService.updateServer(eq(SERVER_ID), any(), any(), any(), any()))
        .thenThrow(new ServerAccessDeniedException("Only the server owner can update this server"));

    mockMvc
        .perform(
            patch("/api/v1/servers/" + SERVER_ID)
                .principal(() -> "owner-username")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.detail").value("Only the server owner can update this server"));
  }

  @Test
  void shouldReturn422WhenNameIsEmpty() throws Exception {
    UpdateServerRequest request = new UpdateServerRequest("", null, null);

    mockMvc
        .perform(
            patch("/api/v1/servers/" + SERVER_ID)
                .principal(() -> "owner-username")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isUnprocessableContent());
  }
}
