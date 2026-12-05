package com.discordia.server.adapter.in.web.controller.role;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.RoleController;
import com.discordia.server.adapter.in.web.dto.role.RoleResponse;
import com.discordia.server.adapter.in.web.dto.role.UpdateRoleRequest;
import com.discordia.server.adapter.in.web.mapper.RoleResponseMapper;
import com.discordia.server.application.result.role.RoleWithPermissions;
import com.discordia.server.application.service.RoleApplicationService;
import com.discordia.server.domain.exception.role.AdministratorSelfRevocationException;
import com.discordia.server.domain.exception.role.RoleAlreadyExistsException;
import com.discordia.server.domain.exception.role.RoleHierarchyViolationException;
import com.discordia.server.domain.exception.role.RoleNotFoundException;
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
class UpdateRoleControllerTest {

  @Autowired private MockMvc mockMvc;

  private final ObjectMapper objectMapper = new ObjectMapper();

  @MockitoBean private RoleApplicationService roleApplicationService;

  @MockitoBean private RoleResponseMapper roleMapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final Long ROLE_ID = 7L;

  @Test
  void shouldReturn200WhenRoleUpdated() throws Exception {
    Instant now = Instant.now();
    Role role =
        new Role(
            ROLE_ID, SERVER_ID, "Moderación", "#112233", 1, now, "mateo", now, "mateo", null, null);
    RoleResponse response =
        new RoleResponse(
            ROLE_ID,
            SERVER_ID,
            "Moderación",
            "#112233",
            1,
            now.toString(),
            List.of("view_channels"));

    when(roleApplicationService.updateRole(eq(ROLE_ID), any(), any(), any(), any(), anyString()))
        .thenReturn(new RoleWithPermissions(role, Set.of()));
    when(roleMapper.toResponse(any(RoleWithPermissions.class))).thenReturn(response);

    mockMvc
        .perform(
            patch("/api/v1/servers/{serverId}/roles/{roleId}", SERVER_ID, ROLE_ID)
                .principal(() -> "mateo")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        new UpdateRoleRequest("Moderación", "#112233", 1, null))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("Moderación"))
        .andExpect(jsonPath("$.position").value(1));
  }

  @Test
  void shouldReturn200WithTheNewPermissionsWhenTheSetIsReplaced() throws Exception {
    Instant now = Instant.now();
    Role role =
        new Role(
            ROLE_ID, SERVER_ID, "Moderación", "#112233", 1, now, "mateo", now, "mateo", null, null);
    RoleResponse response =
        new RoleResponse(
            ROLE_ID, SERVER_ID, "Moderación", "#112233", 1, now.toString(), List.of("ban_members"));

    when(roleApplicationService.updateRole(eq(ROLE_ID), any(), any(), any(), any(), anyString()))
        .thenReturn(new RoleWithPermissions(role, Set.of()));
    when(roleMapper.toResponse(any(RoleWithPermissions.class))).thenReturn(response);

    mockMvc
        .perform(
            patch("/api/v1/servers/{serverId}/roles/{roleId}", SERVER_ID, ROLE_ID)
                .principal(() -> "mateo")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        new UpdateRoleRequest(null, null, null, List.of("ban_members")))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.permissions[0]").value("ban_members"));
  }

  @Test
  void shouldReturn404WhenRoleDoesNotExist() throws Exception {
    when(roleApplicationService.updateRole(eq(ROLE_ID), any(), any(), any(), any(), anyString()))
        .thenThrow(new RoleNotFoundException("Role not found with id " + ROLE_ID));

    mockMvc
        .perform(
            patch("/api/v1/servers/{serverId}/roles/{roleId}", SERVER_ID, ROLE_ID)
                .principal(() -> "mateo")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        new UpdateRoleRequest("Admin", null, null, null))))
        .andExpect(status().isNotFound());
  }

  @Test
  void shouldReturn409WhenNameAlreadyExists() throws Exception {
    when(roleApplicationService.updateRole(eq(ROLE_ID), any(), any(), any(), any(), anyString()))
        .thenThrow(new RoleAlreadyExistsException("A role with name 'Admin' already exists."));

    mockMvc
        .perform(
            patch("/api/v1/servers/{serverId}/roles/{roleId}", SERVER_ID, ROLE_ID)
                .principal(() -> "mateo")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        new UpdateRoleRequest("Admin", null, null, null))))
        .andExpect(status().isConflict());
  }

  /**
   * El rechazo de jerarquía llega como 403 con su propio {@code type}: comparte estado con la falta
   * de permiso y el cliente traduce por status, así que sin el type mostraría el mensaje de que no
   * tiene permisos en vez de que el rol está por encima del suyo.
   */
  @Test
  void shouldReturn403WithItsOwnTypeWhenTheRoleOutranksTheRequester() throws Exception {
    when(roleApplicationService.updateRole(eq(ROLE_ID), any(), any(), any(), any(), anyString()))
        .thenThrow(
            new RoleHierarchyViolationException(
                "Cannot edit a role that is above your own in the hierarchy"));

    mockMvc
        .perform(
            patch("/api/v1/servers/{serverId}/roles/{roleId}", SERVER_ID, ROLE_ID)
                .principal(() -> "mateo")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(new UpdateRoleRequest(null, null, 0, null))))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.type").value(RoleHierarchyViolationException.PROBLEM_TYPE));
  }

  /** Quitarse {@code administrator} propio es 409: no es falta de permiso sino estado inválido. */
  @Test
  void shouldReturn409WhenRevokingAdministratorFromYourOwnRole() throws Exception {
    when(roleApplicationService.updateRole(eq(ROLE_ID), any(), any(), any(), any(), anyString()))
        .thenThrow(
            new AdministratorSelfRevocationException(
                "Cannot remove the 'administrator' permission from your own role"));

    mockMvc
        .perform(
            patch("/api/v1/servers/{serverId}/roles/{roleId}", SERVER_ID, ROLE_ID)
                .principal(() -> "mateo")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        new UpdateRoleRequest(null, null, null, List.of("view_channels")))))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.type").value(AdministratorSelfRevocationException.PROBLEM_TYPE));
  }

  @Test
  void shouldReturn422WhenPositionIsNegative() throws Exception {
    mockMvc
        .perform(
            patch("/api/v1/servers/{serverId}/roles/{roleId}", SERVER_ID, ROLE_ID)
                .principal(() -> "mateo")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(new UpdateRoleRequest(null, null, -1, null))))
        .andExpect(status().isUnprocessableContent());
  }

  @Test
  void shouldReturn422WhenPermissionCodeIsUnknown() throws Exception {
    mockMvc
        .perform(
            patch("/api/v1/servers/{serverId}/roles/{roleId}", SERVER_ID, ROLE_ID)
                .principal(() -> "mateo")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        new UpdateRoleRequest(null, null, null, List.of("manage_everything")))))
        .andExpect(status().isUnprocessableContent());
  }
}
