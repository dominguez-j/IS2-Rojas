package com.discordia.server.adapter.in.web.controller.server;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.ServerController;
import com.discordia.server.adapter.in.web.dto.server.CreateServerRequest;
import com.discordia.server.adapter.in.web.dto.server.ServerResponse;
import com.discordia.server.adapter.in.web.mapper.ServerResponseMapper;
import com.discordia.server.application.service.ServerApplicationService;
import com.discordia.server.domain.exception.server.ServerAlreadyExistsException;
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
class CreateServerControllerTest {

  @Autowired private MockMvc mockMvc;

  private final ObjectMapper objectMapper = new ObjectMapper();

  @MockitoBean private ServerApplicationService serverApplicationService;

  @MockitoBean private ServerResponseMapper mapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String OWNER_USERNAME = "owner-username";

  @Test
  void shouldReturn201WhenServerCreatedSuccessfully() throws Exception {
    CreateServerRequest request = new CreateServerRequest("Comunidad Dev", "Servidor de pruebas");
    Instant now = Instant.now();
    Server server =
        new Server(
            SERVER_ID,
            "Comunidad Dev",
            "Servidor de pruebas",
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
            SERVER_ID, "Comunidad Dev", "Servidor de pruebas", OWNER_USERNAME, null, now, now);

    when(serverApplicationService.createServer(
            eq("Comunidad Dev"), eq("Servidor de pruebas"), any()))
        .thenReturn(server);
    when(mapper.toResponse(any(Server.class))).thenReturn(response);

    mockMvc
        .perform(
            post("/api/v1/servers/")
                .principal(() -> "owner-username")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.serverId").value(SERVER_ID.toString()))
        .andExpect(jsonPath("$.name").value("Comunidad Dev"));
  }

  @Test
  void shouldReturn422WhenNameIsBlank() throws Exception {
    CreateServerRequest request = new CreateServerRequest("", "Servidor sin nombre");

    mockMvc
        .perform(
            post("/api/v1/servers/")
                .principal(() -> "owner-username")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isUnprocessableContent());
  }

  @Test
  void shouldReturn409WhenServerAlreadyExists() throws Exception {
    CreateServerRequest request = new CreateServerRequest("Comunidad Dev", "Servidor duplicado");

    when(serverApplicationService.createServer(eq("Comunidad Dev"), any(), any()))
        .thenThrow(new ServerAlreadyExistsException("Server name already in use"));

    mockMvc
        .perform(
            post("/api/v1/servers/")
                .principal(() -> "owner-username")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value("Server name already in use"));
  }
}
