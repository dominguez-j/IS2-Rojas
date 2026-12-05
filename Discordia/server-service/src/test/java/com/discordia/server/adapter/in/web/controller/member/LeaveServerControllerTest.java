package com.discordia.server.adapter.in.web.controller.member;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.ServerMemberController;
import com.discordia.server.adapter.in.web.mapper.RoleResponseMapper;
import com.discordia.server.adapter.in.web.mapper.ServerMemberResponseMapper;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.service.RoleApplicationService;
import com.discordia.server.application.service.ServerMemberApplicationService;
import com.discordia.server.domain.exception.member.MemberNotFoundException;
import com.discordia.server.domain.exception.member.OwnerCannotLeaveServerException;
import java.security.Principal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ServerMemberController.class)
class LeaveServerControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private ServerMemberApplicationService serverMemberService;

  @MockitoBean private RoleApplicationService roleApplicationService;

  @MockitoBean private ServerMemberResponseMapper serverMemberMapper;

  @MockitoBean private RoleResponseMapper roleMapper;

  @MockitoBean private MemberRoleRepositoryPort memberRoleRepositoryPort;

  @MockitoBean private RoleRepositoryPort roleRepositoryPort;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String USERNAME = "lucia";
  private static final Principal PRINCIPAL = USERNAME::toString;
  private static final String URL = "/api/v1/servers/" + SERVER_ID + "/members/me";

  @Test
  void shouldReturn204WhenTheMemberLeaves() throws Exception {
    mockMvc.perform(delete(URL).principal(PRINCIPAL)).andExpect(status().isNoContent());

    verify(serverMemberService).leaveServer(SERVER_ID, USERNAME);
  }

  @Test
  void shouldNotBeRoutedAsAKickOfAUserNamedMe() throws Exception {
    mockMvc.perform(delete(URL).principal(PRINCIPAL)).andExpect(status().isNoContent());

    verify(serverMemberService, never()).kickMember(any(), any(), any());
  }

  @Test
  void shouldReturn404WhenTheUserIsNotAMember() throws Exception {
    doThrow(new MemberNotFoundException("User lucia is not a member of server " + SERVER_ID))
        .when(serverMemberService)
        .leaveServer(SERVER_ID, USERNAME);

    mockMvc
        .perform(delete(URL).principal(PRINCIPAL))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.status").value(404));
  }

  @Test
  void shouldReturn409WhenTheOwnerTriesToLeave() throws Exception {
    doThrow(
            new OwnerCannotLeaveServerException(
                "The server owner cannot leave the server; transfer ownership or delete it first"))
        .when(serverMemberService)
        .leaveServer(SERVER_ID, USERNAME);

    mockMvc
        .perform(delete(URL).principal(PRINCIPAL))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.status").value(409));
  }

  @Test
  void shouldReturn400WhenTheServerIdIsMalformed() throws Exception {
    mockMvc
        .perform(delete("/api/v1/servers/no-es-un-uuid/members/me").principal(PRINCIPAL))
        .andExpect(status().isBadRequest());
  }
}
