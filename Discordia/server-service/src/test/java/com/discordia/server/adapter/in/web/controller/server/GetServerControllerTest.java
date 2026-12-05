package com.discordia.server.adapter.in.web.controller.server;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.ServerController;
import com.discordia.server.adapter.in.web.dto.server.ServerDetailResponse;
import com.discordia.server.adapter.in.web.dto.server.ServerResponse;
import com.discordia.server.adapter.in.web.mapper.ServerResponseMapper;
import com.discordia.server.application.result.server.ServerWithPermissions;
import com.discordia.server.application.service.ServerApplicationService;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.EffectivePermissions;
import com.discordia.server.domain.model.Server;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ServerController.class)
class GetServerControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private ServerApplicationService serverApplicationService;

  @MockitoBean private ServerResponseMapper mapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String OWNER_USERNAME = "owner-username";

  @Test
  void shouldReturn200WhenServerExists() throws Exception {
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
    ServerDetailResponse response =
        new ServerDetailResponse(
            SERVER_ID,
            "Comunidad Dev",
            "Servidor de pruebas",
            OWNER_USERNAME,
            42L,
            now,
            now,
            List.of("administrator"));

    when(serverApplicationService.getServerDetail(SERVER_ID, OWNER_USERNAME))
        .thenReturn(new ServerWithPermissions(server, EffectivePermissions.none()));
    when(mapper.toDetailResponse(any(Server.class), any())).thenReturn(response);

    mockMvc
        .perform(get("/api/v1/servers/" + SERVER_ID).principal(OWNER_USERNAME::toString))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.serverId").value(SERVER_ID.toString()))
        .andExpect(jsonPath("$.name").value("Comunidad Dev"))
        .andExpect(jsonPath("$.defaultRoleId").value(42))
        .andExpect(jsonPath("$.myPermissions[0]").value("administrator"));
  }

  @Test
  void shouldReturn404WhenServerNotFound() throws Exception {
    UUID missingId = UUID.fromString("00000000-0000-0000-0000-000000000999");
    when(serverApplicationService.getServerDetail(missingId, OWNER_USERNAME))
        .thenThrow(new ServerNotFoundException("Server not found with id " + missingId));

    mockMvc
        .perform(get("/api/v1/servers/" + missingId).principal(OWNER_USERNAME::toString))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.detail").value("Server not found with id " + missingId));
  }

  @Test
  void shouldReturn200WithListOfServers() throws Exception {
    Instant now = Instant.now();
    Server server =
        new Server(
            SERVER_ID,
            "Alpha",
            "First server",
            OWNER_USERNAME,
            null,
            now,
            OWNER_USERNAME,
            now,
            OWNER_USERNAME,
            null,
            null);
    ServerResponse response =
        new ServerResponse(SERVER_ID, "Alpha", "First server", OWNER_USERNAME, null, now, now);

    when(serverApplicationService.listServersByUser(OWNER_USERNAME)).thenReturn(List.of(server));
    when(mapper.toResponse(any(Server.class))).thenReturn(response);

    mockMvc
        .perform(get("/api/v1/servers/").principal(OWNER_USERNAME::toString))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$").isArray())
        .andExpect(jsonPath("$[0].serverId").value(SERVER_ID.toString()))
        .andExpect(jsonPath("$[0].name").value("Alpha"));
  }
}
