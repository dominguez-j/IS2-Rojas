package com.discordia.server.adapter.in.web.controller.role;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.RoleController;
import com.discordia.server.adapter.in.web.mapper.RoleResponseMapper;
import com.discordia.server.application.service.RoleApplicationService;
import com.discordia.server.domain.exception.role.DefaultRoleDeletionException;
import com.discordia.server.domain.exception.role.EveryoneRoleProtectedException;
import com.discordia.server.domain.exception.role.RoleAlreadyExistsException;
import com.discordia.server.domain.exception.role.RoleNotFoundException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.model.Role;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(RoleController.class)
class DeleteRoleControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private RoleApplicationService roleApplicationService;

  @MockitoBean private RoleResponseMapper roleMapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final Long ROLE_ID = 7L;

  @Test
  void shouldReturn204WhenRoleDeleted() throws Exception {
    Instant now = Instant.now();
    Role deleted =
        new Role(
            ROLE_ID,
            SERVER_ID,
            "Moderador",
            "#5B6EF5",
            0,
            now,
            "mateo",
            now,
            "mateo",
            now,
            "mateo");
    when(roleApplicationService.deleteRole(eq(ROLE_ID), anyString())).thenReturn(deleted);

    mockMvc
        .perform(
            delete("/api/v1/servers/{serverId}/roles/{roleId}", SERVER_ID, ROLE_ID)
                .principal(() -> "mateo"))
        .andExpect(status().isNoContent());

    verify(roleApplicationService).deleteRole(ROLE_ID, "mateo");
  }

  @Test
  void shouldReturn404WhenRoleDoesNotExist() throws Exception {
    when(roleApplicationService.deleteRole(eq(ROLE_ID), anyString()))
        .thenThrow(new RoleNotFoundException("Role not found with id " + ROLE_ID));

    mockMvc
        .perform(
            delete("/api/v1/servers/{serverId}/roles/{roleId}", SERVER_ID, ROLE_ID)
                .principal(() -> "mateo"))
        .andExpect(status().isNotFound());
  }

  @Test
  void shouldReturn409WhenRoleIsTheEveryoneRole() throws Exception {
    when(roleApplicationService.deleteRole(eq(ROLE_ID), anyString()))
        .thenThrow(new EveryoneRoleProtectedException("Cannot delete the @everyone role"));

    mockMvc
        .perform(
            delete("/api/v1/servers/{serverId}/roles/{roleId}", SERVER_ID, ROLE_ID)
                .principal(() -> "mateo"))
        .andExpect(status().isConflict());
  }

  @Test
  void shouldReturn403WhenRequesterIsNotTheOwner() throws Exception {
    when(roleApplicationService.deleteRole(eq(ROLE_ID), anyString()))
        .thenThrow(new ServerAccessDeniedException("Only the server owner can manage roles"));

    mockMvc
        .perform(
            delete("/api/v1/servers/{serverId}/roles/{roleId}", SERVER_ID, ROLE_ID)
                .principal(() -> "other"))
        .andExpect(status().isForbidden());
  }

  /**
   * El rechazo llega como 409 con su propio {@code type}: ese estado ya significa "nombre repetido"
   * para el cliente, así que sin el type mostraría el mensaje equivocado.
   */
  @Test
  void shouldReturn409WithItsOwnTypeWhenTheRoleIsTheDefaultOne() throws Exception {
    when(roleApplicationService.deleteRole(eq(ROLE_ID), anyString()))
        .thenThrow(
            new DefaultRoleDeletionException(
                "Cannot delete the role configured as the server's default role; unset it as the"
                    + " default role first"));

    mockMvc
        .perform(
            delete("/api/v1/servers/{serverId}/roles/{roleId}", SERVER_ID, ROLE_ID)
                .principal(() -> "mateo"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.type").value(DefaultRoleDeletionException.PROBLEM_TYPE));
  }

  /** El 409 sin type propio sigue siendo el conflicto que el cliente ya conocía. */
  @Test
  void shouldKeepAboutBlankOnThePlainConflict() throws Exception {
    when(roleApplicationService.deleteRole(eq(ROLE_ID), anyString()))
        .thenThrow(new RoleAlreadyExistsException("A role with name 'Admin' already exists."));

    mockMvc
        .perform(
            delete("/api/v1/servers/{serverId}/roles/{roleId}", SERVER_ID, ROLE_ID)
                .principal(() -> "mateo"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.type").value("about:blank"));
  }
}
