package com.discordia.server.adapter.in.web.controller.role;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.RoleController;
import com.discordia.server.adapter.in.web.dto.role.CreateRoleRequest;
import com.discordia.server.adapter.in.web.dto.role.RoleResponse;
import com.discordia.server.adapter.in.web.mapper.RoleResponseMapper;
import com.discordia.server.application.result.role.RoleWithPermissions;
import com.discordia.server.application.service.RoleApplicationService;
import com.discordia.server.domain.exception.role.RoleAlreadyExistsException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.Role;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(RoleController.class)
class CreateRoleControllerTest {

  @Autowired private MockMvc mockMvc;

  private final ObjectMapper objectMapper = new ObjectMapper();

  @MockitoBean private RoleApplicationService roleApplicationService;

  @MockitoBean private RoleResponseMapper roleMapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final Long ROLE_ID = 7L;

  @Test
  void shouldReturn201WhenRoleCreated() throws Exception {
    Instant now = Instant.now();
    Role role =
        new Role(
            ROLE_ID, SERVER_ID, "Moderador", "#5B6EF5", 0, now, "mateo", now, "mateo", null, null);
    RoleResponse response =
        new RoleResponse(
            ROLE_ID,
            SERVER_ID,
            "Moderador",
            "#5B6EF5",
            0,
            now.toString(),
            List.of("view_channels"));

    when(roleApplicationService.createRole(
            eq(SERVER_ID), anyString(), anyString(), any(), anyString()))
        .thenReturn(new RoleWithPermissions(role, Set.of()));
    when(roleMapper.toResponse(any(RoleWithPermissions.class))).thenReturn(response);

    mockMvc
        .perform(
            post("/api/v1/servers/{serverId}/roles", SERVER_ID)
                .principal(() -> "mateo")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        new CreateRoleRequest("Moderador", "#5B6EF5", null))))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.roleId").value(ROLE_ID))
        .andExpect(jsonPath("$.name").value("Moderador"))
        .andExpect(jsonPath("$.color").value("#5B6EF5"));
  }

  @Test
  void shouldReturn201WithTheGrantedPermissionsWhenTheRequestIncludesThem() throws Exception {
    Instant now = Instant.now();
    Role role =
        new Role(
            ROLE_ID, SERVER_ID, "Moderador", "#5B6EF5", 0, now, "mateo", now, "mateo", null, null);
    RoleResponse response =
        new RoleResponse(
            ROLE_ID,
            SERVER_ID,
            "Moderador",
            "#5B6EF5",
            0,
            now.toString(),
            List.of("view_channels", "send_messages"));

    when(roleApplicationService.createRole(
            eq(SERVER_ID), anyString(), anyString(), any(), anyString()))
        .thenReturn(new RoleWithPermissions(role, Set.of()));
    when(roleMapper.toResponse(any(RoleWithPermissions.class))).thenReturn(response);

    mockMvc
        .perform(
            post("/api/v1/servers/{serverId}/roles", SERVER_ID)
                .principal(() -> "mateo")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        new CreateRoleRequest(
                            "Moderador", "#5B6EF5", List.of("view_channels", "send_messages")))))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.permissions[0]").value("view_channels"))
        .andExpect(jsonPath("$.permissions[1]").value("send_messages"));
  }

  @Test
  void shouldReturn403WhenRequesterIsNotTheOwner() throws Exception {
    when(roleApplicationService.createRole(
            eq(SERVER_ID), anyString(), anyString(), any(), anyString()))
        .thenThrow(new ServerAccessDeniedException("Only the server owner can manage roles"));

    mockMvc
        .perform(
            post("/api/v1/servers/{serverId}/roles", SERVER_ID)
                .principal(() -> "other")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        new CreateRoleRequest("Moderador", "#5B6EF5", null))))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.detail").value("Only the server owner can manage roles"));
  }

  @Test
  void shouldReturn409WhenRoleNameAlreadyExists() throws Exception {
    when(roleApplicationService.createRole(
            eq(SERVER_ID), anyString(), anyString(), any(), anyString()))
        .thenThrow(new RoleAlreadyExistsException("A role with name 'Moderador' already exists."));

    mockMvc
        .perform(
            post("/api/v1/servers/{serverId}/roles", SERVER_ID)
                .principal(() -> "mateo")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        new CreateRoleRequest("Moderador", "#5B6EF5", null))))
        .andExpect(status().isConflict());
  }

  @Test
  void shouldReturn404WhenServerDoesNotExist() throws Exception {
    when(roleApplicationService.createRole(
            eq(SERVER_ID), anyString(), anyString(), any(), anyString()))
        .thenThrow(new ServerNotFoundException("Server not found with id " + SERVER_ID));

    mockMvc
        .perform(
            post("/api/v1/servers/{serverId}/roles", SERVER_ID)
                .principal(() -> "mateo")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        new CreateRoleRequest("Moderador", "#5B6EF5", null))))
        .andExpect(status().isNotFound());
  }

  @Test
  void shouldReturn422WhenColorIsInvalid() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/servers/{serverId}/roles", SERVER_ID)
                .principal(() -> "mateo")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        new CreateRoleRequest("Moderador", "azul", null))))
        .andExpect(status().isUnprocessableContent());
  }

  @Test
  void shouldReturn422WhenPermissionCodeIsUnknown() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/servers/{serverId}/roles", SERVER_ID)
                .principal(() -> "mateo")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        new CreateRoleRequest(
                            "Moderador", "#5B6EF5", List.of("manage_everything")))))
        .andExpect(status().isUnprocessableContent());
  }

  @Test
  void shouldReturn422WhenNameIsBlank() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/servers/{serverId}/roles", SERVER_ID)
                .principal(() -> "mateo")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(new CreateRoleRequest("  ", "#5B6EF5", null))))
        .andExpect(status().isUnprocessableContent());
  }
}
