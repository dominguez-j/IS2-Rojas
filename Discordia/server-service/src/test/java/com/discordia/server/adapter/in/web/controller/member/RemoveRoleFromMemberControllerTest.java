package com.discordia.server.adapter.in.web.controller.member;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.ServerMemberController;
import com.discordia.server.adapter.in.web.mapper.RoleResponseMapper;
import com.discordia.server.adapter.in.web.mapper.ServerMemberResponseMapper;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.service.RoleApplicationService;
import com.discordia.server.application.service.ServerMemberApplicationService;
import com.discordia.server.domain.exception.role.MemberRoleNotAssignedException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.model.MemberRole;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ServerMemberController.class)
class RemoveRoleFromMemberControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private ServerMemberApplicationService serverMemberService;

  @MockitoBean private RoleApplicationService roleApplicationService;

  @MockitoBean private ServerMemberResponseMapper serverMemberMapper;

  @MockitoBean private RoleResponseMapper roleMapper;

  @MockitoBean private MemberRoleRepositoryPort memberRoleRepositoryPort;

  @MockitoBean private RoleRepositoryPort roleRepositoryPort;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final Long ROLE_ID = 7L;

  @Test
  void shouldReturn204WhenRoleRemoved() throws Exception {
    Instant now = Instant.now();
    MemberRole removed =
        new MemberRole(SERVER_ID, "lucia", ROLE_ID, now, "mateo", now, "mateo", now, "mateo");
    when(roleApplicationService.removeRoleFromMember(SERVER_ID, "lucia", ROLE_ID, "mateo"))
        .thenReturn(removed);

    mockMvc
        .perform(
            delete(
                    "/api/v1/servers/{serverId}/members/{username}/roles/{roleId}",
                    SERVER_ID,
                    "lucia",
                    ROLE_ID)
                .principal(() -> "mateo"))
        .andExpect(status().isNoContent());

    verify(roleApplicationService).removeRoleFromMember(SERVER_ID, "lucia", ROLE_ID, "mateo");
  }

  @Test
  void shouldReturn404WhenRoleIsNotAssigned() throws Exception {
    when(roleApplicationService.removeRoleFromMember(
            eq(SERVER_ID), eq("lucia"), eq(ROLE_ID), anyString()))
        .thenThrow(new MemberRoleNotAssignedException("Role 7 is not assigned to lucia"));

    mockMvc
        .perform(
            delete(
                    "/api/v1/servers/{serverId}/members/{username}/roles/{roleId}",
                    SERVER_ID,
                    "lucia",
                    ROLE_ID)
                .principal(() -> "mateo"))
        .andExpect(status().isNotFound());
  }

  @Test
  void shouldReturn403WhenRequesterIsNotTheOwner() throws Exception {
    when(roleApplicationService.removeRoleFromMember(
            eq(SERVER_ID), eq("lucia"), eq(ROLE_ID), anyString()))
        .thenThrow(new ServerAccessDeniedException("Only the server owner can manage roles"));

    mockMvc
        .perform(
            delete(
                    "/api/v1/servers/{serverId}/members/{username}/roles/{roleId}",
                    SERVER_ID,
                    "lucia",
                    ROLE_ID)
                .principal(() -> "other"))
        .andExpect(status().isForbidden());
  }
}
