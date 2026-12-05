package com.discordia.server.adapter.in.web.controller.role;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.RoleController;
import com.discordia.server.adapter.in.web.dto.role.RoleResponse;
import com.discordia.server.adapter.in.web.mapper.RoleResponseMapper;
import com.discordia.server.application.result.role.RoleWithPermissions;
import com.discordia.server.application.service.RoleApplicationService;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Role;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(RoleController.class)
class GetRolesByServerControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private RoleApplicationService roleApplicationService;

  @MockitoBean private RoleResponseMapper roleMapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");

  @Test
  void shouldReturn200WithRolesAndTheirPermissions() throws Exception {
    Instant now = Instant.now();
    Role role =
        new Role(7L, SERVER_ID, "Moderador", "#5B6EF5", 0, now, "mateo", now, "mateo", null, null);
    RoleResponse response =
        new RoleResponse(
            7L, SERVER_ID, "Moderador", "#5B6EF5", 0, now.toString(), List.of("view_channels"));

    when(roleApplicationService.getRolesByServer(SERVER_ID))
        .thenReturn(List.of(new RoleWithPermissions(role, Set.of(Permission.VIEW_CHANNELS))));
    when(roleMapper.toResponse(any(RoleWithPermissions.class))).thenReturn(response);

    mockMvc
        .perform(get("/api/v1/servers/{serverId}/roles", SERVER_ID))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$").isArray())
        .andExpect(jsonPath("$[0].roleId").value(7))
        .andExpect(jsonPath("$[0].name").value("Moderador"))
        .andExpect(jsonPath("$[0].permissions[0]").value("view_channels"));
  }

  @Test
  void shouldReturn404WhenServerDoesNotExist() throws Exception {
    UUID missingId = UUID.fromString("00000000-0000-0000-0000-000000000999");
    when(roleApplicationService.getRolesByServer(missingId))
        .thenThrow(new ServerNotFoundException("Server not found with id " + missingId));

    mockMvc
        .perform(get("/api/v1/servers/{serverId}/roles", missingId))
        .andExpect(status().isNotFound());
  }
}
