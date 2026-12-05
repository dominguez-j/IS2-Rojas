package com.discordia.server.adapter.in.web.controller.member;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.ServerMemberController;
import com.discordia.server.adapter.in.web.dto.member.ServerMemberResponse;
import com.discordia.server.adapter.in.web.mapper.RoleResponseMapper;
import com.discordia.server.adapter.in.web.mapper.ServerMemberResponseMapper;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.service.RoleApplicationService;
import com.discordia.server.application.service.ServerMemberApplicationService;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.ServerMember;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ServerMemberController.class)
class ListServerMembersControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private ServerMemberApplicationService serverMemberService;

  @MockitoBean private RoleApplicationService roleApplicationService;

  @MockitoBean private ServerMemberResponseMapper serverMemberMapper;

  @MockitoBean private RoleResponseMapper roleMapper;

  @MockitoBean private MemberRoleRepositoryPort memberRoleRepositoryPort;

  @MockitoBean private RoleRepositoryPort roleRepositoryPort;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String USERNAME = "username";
  private static final Long ROLE_ID = 7L;

  @Test
  void shouldReturn200WithMembers() throws Exception {
    Instant now = Instant.now();
    ServerMember member = new ServerMember(SERVER_ID, USERNAME, now);
    ServerMemberResponse response = new ServerMemberResponse(SERVER_ID, USERNAME, now, List.of());

    when(serverMemberService.listMembers(SERVER_ID, null)).thenReturn(List.of(member));
    when(serverMemberMapper.toResponse(any(ServerMember.class), any())).thenReturn(response);

    mockMvc
        .perform(get("/api/v1/servers/" + SERVER_ID + "/members"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$").isArray())
        .andExpect(jsonPath("$[0].username").value(USERNAME));
  }

  @Test
  void shouldReturn200WithMembersFilteredByRole() throws Exception {
    Instant now = Instant.now();
    ServerMember member = new ServerMember(SERVER_ID, USERNAME, now);
    ServerMemberResponse response = new ServerMemberResponse(SERVER_ID, USERNAME, now, List.of());

    when(serverMemberService.listMembers(SERVER_ID, ROLE_ID)).thenReturn(List.of(member));
    when(serverMemberMapper.toResponse(any(ServerMember.class), any())).thenReturn(response);

    mockMvc
        .perform(
            get("/api/v1/servers/" + SERVER_ID + "/members")
                .param("roleId", String.valueOf(ROLE_ID)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].username").value(USERNAME));

    verify(serverMemberService).listMembers(SERVER_ID, ROLE_ID);
  }

  @Test
  void shouldReturn404WhenServerNotFound() throws Exception {
    UUID missingId = UUID.fromString("00000000-0000-0000-0000-000000000999");
    when(serverMemberService.listMembers(missingId, null))
        .thenThrow(new ServerNotFoundException("Server not found with id " + missingId));

    mockMvc
        .perform(get("/api/v1/servers/" + missingId + "/members"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.detail").value("Server not found with id " + missingId));
  }
}
