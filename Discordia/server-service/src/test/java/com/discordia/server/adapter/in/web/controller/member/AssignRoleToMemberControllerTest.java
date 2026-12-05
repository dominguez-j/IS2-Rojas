package com.discordia.server.adapter.in.web.controller.member;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.ServerMemberController;
import com.discordia.server.adapter.in.web.dto.role.MemberRoleResponse;
import com.discordia.server.adapter.in.web.mapper.RoleResponseMapper;
import com.discordia.server.adapter.in.web.mapper.ServerMemberResponseMapper;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.service.RoleApplicationService;
import com.discordia.server.application.service.ServerMemberApplicationService;
import com.discordia.server.domain.exception.InvalidUsernameException;
import com.discordia.server.domain.exception.member.MemberNotFoundException;
import com.discordia.server.domain.exception.role.MemberRoleAlreadyAssignedException;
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
class AssignRoleToMemberControllerTest {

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
  void shouldReturn201WhenRoleAssigned() throws Exception {
    Instant now = Instant.now();
    MemberRole assignment =
        new MemberRole(SERVER_ID, "lucia", ROLE_ID, now, "mateo", now, "mateo", null, null);
    when(roleApplicationService.assignRoleToMember(SERVER_ID, "lucia", ROLE_ID, "mateo"))
        .thenReturn(assignment);
    when(roleMapper.toResponse(assignment))
        .thenReturn(new MemberRoleResponse(SERVER_ID, "lucia", ROLE_ID, now.toString()));

    mockMvc
        .perform(
            post(
                    "/api/v1/servers/{serverId}/members/{username}/roles/{roleId}",
                    SERVER_ID,
                    "lucia",
                    ROLE_ID)
                .principal(() -> "mateo"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.memberUsername").value("lucia"))
        .andExpect(jsonPath("$.roleId").value(ROLE_ID));

    verify(roleApplicationService).assignRoleToMember(SERVER_ID, "lucia", ROLE_ID, "mateo");
  }

  @Test
  void shouldReturn404WhenMemberIsNotAMember() throws Exception {
    when(roleApplicationService.assignRoleToMember(
            eq(SERVER_ID), eq("lucia"), eq(ROLE_ID), anyString()))
        .thenThrow(
            new MemberNotFoundException("User lucia is not a member of server " + SERVER_ID));

    mockMvc
        .perform(
            post(
                    "/api/v1/servers/{serverId}/members/{username}/roles/{roleId}",
                    SERVER_ID,
                    "lucia",
                    ROLE_ID)
                .principal(() -> "mateo"))
        .andExpect(status().isNotFound());
  }

  @Test
  void shouldReturn409WhenRoleIsAlreadyAssigned() throws Exception {
    when(roleApplicationService.assignRoleToMember(
            eq(SERVER_ID), eq("lucia"), eq(ROLE_ID), anyString()))
        .thenThrow(new MemberRoleAlreadyAssignedException("Role 7 is already assigned to lucia"));

    mockMvc
        .perform(
            post(
                    "/api/v1/servers/{serverId}/members/{username}/roles/{roleId}",
                    SERVER_ID,
                    "lucia",
                    ROLE_ID)
                .principal(() -> "mateo"))
        .andExpect(status().isConflict());
  }

  @Test
  void shouldReturn422WhenUsernameIsInvalid() throws Exception {
    when(roleApplicationService.assignRoleToMember(
            eq(SERVER_ID), eq("0"), eq(ROLE_ID), anyString()))
        .thenThrow(new InvalidUsernameException("Invalid username length"));

    mockMvc
        .perform(
            post(
                    "/api/v1/servers/{serverId}/members/{username}/roles/{roleId}",
                    SERVER_ID,
                    "0",
                    ROLE_ID)
                .principal(() -> "mateo"))
        .andExpect(status().isUnprocessableEntity());
  }

  @Test
  void shouldReturn403WhenRequesterIsNotTheOwner() throws Exception {
    when(roleApplicationService.assignRoleToMember(
            eq(SERVER_ID), eq("lucia"), eq(ROLE_ID), anyString()))
        .thenThrow(new ServerAccessDeniedException("Only the server owner can manage roles"));

    mockMvc
        .perform(
            post(
                    "/api/v1/servers/{serverId}/members/{username}/roles/{roleId}",
                    SERVER_ID,
                    "lucia",
                    ROLE_ID)
                .principal(() -> "other"))
        .andExpect(status().isForbidden());
  }
}
