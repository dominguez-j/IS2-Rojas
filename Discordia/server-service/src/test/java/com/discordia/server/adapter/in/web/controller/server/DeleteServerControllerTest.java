package com.discordia.server.adapter.in.web.controller.server;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.ServerController;
import com.discordia.server.adapter.in.web.mapper.ServerResponseMapper;
import com.discordia.server.application.service.ServerApplicationService;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ServerController.class)
class DeleteServerControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private ServerApplicationService serverApplicationService;

  @MockitoBean private ServerResponseMapper mapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

  @Test
  void shouldReturn204WhenServerDeleted() throws Exception {
    doNothing().when(serverApplicationService).deleteServer(eq(SERVER_ID), any());

    mockMvc
        .perform(delete("/api/v1/servers/" + SERVER_ID).principal(() -> "owner-username"))
        .andExpect(status().isNoContent());
  }

  @Test
  void shouldReturn404WhenServerNotFound() throws Exception {
    UUID missingId = UUID.fromString("00000000-0000-0000-0000-000000000999");
    doThrow(new ServerNotFoundException("Server not found with id " + missingId))
        .when(serverApplicationService)
        .deleteServer(eq(missingId), any());

    mockMvc
        .perform(delete("/api/v1/servers/" + missingId).principal(() -> "owner-username"))
        .andExpect(status().isNotFound());
  }

  @Test
  void shouldReturn403WhenRequesterIsNotOwner() throws Exception {
    doThrow(new ServerAccessDeniedException("Only the server owner can delete this server"))
        .when(serverApplicationService)
        .deleteServer(eq(SERVER_ID), any());

    mockMvc
        .perform(delete("/api/v1/servers/" + SERVER_ID).principal(() -> "owner-username"))
        .andExpect(status().isForbidden());
  }
}
