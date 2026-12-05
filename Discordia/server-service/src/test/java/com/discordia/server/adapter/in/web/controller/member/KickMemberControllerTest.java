package com.discordia.server.adapter.in.web.controller.member;

import static org.mockito.Mockito.doThrow;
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
import com.discordia.server.domain.exception.member.MemberHierarchyViolationException;
import com.discordia.server.domain.exception.member.MemberNotFoundException;
import com.discordia.server.domain.exception.member.OwnerCannotBeRemovedFromServerException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import java.security.Principal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ServerMemberController.class)
class KickMemberControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private ServerMemberApplicationService serverMemberService;

  @MockitoBean private RoleApplicationService roleApplicationService;

  @MockitoBean private ServerMemberResponseMapper serverMemberMapper;

  @MockitoBean private RoleResponseMapper roleMapper;

  @MockitoBean private MemberRoleRepositoryPort memberRoleRepositoryPort;

  @MockitoBean private RoleRepositoryPort roleRepositoryPort;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String REQUESTER = "mateo";
  private static final String TARGET = "lucia";
  private static final Principal PRINCIPAL = REQUESTER::toString;
  private static final String URL = "/api/v1/servers/" + SERVER_ID + "/members/" + TARGET;

  @Test
  void shouldReturn204WhenMemberIsKicked() throws Exception {
    mockMvc.perform(delete(URL).principal(PRINCIPAL)).andExpect(status().isNoContent());

    verify(serverMemberService).kickMember(SERVER_ID, TARGET, null, null, REQUESTER);
  }

  @Test
  void shouldReturn403WithoutTheKickPermission() throws Exception {
    doThrow(new ServerAccessDeniedException("User mateo lacks the 'kick_members' permission"))
        .when(serverMemberService)
        .kickMember(SERVER_ID, TARGET, null, null, REQUESTER);

    mockMvc
        .perform(delete(URL).principal(PRINCIPAL))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.status").value(403));
  }

  /**
   * El 403 de jerarquía lleva su propio {@code type}: comparte estado con la falta de permiso y el
   * cliente traduce por status, así que sin esto mostraría el mensaje equivocado.
   */
  @Test
  void shouldReturn403WithItsOwnTypeWhenTheTargetOutranksTheRequester() throws Exception {
    doThrow(
            new MemberHierarchyViolationException(
                "Cannot moderate a member with an equal or higher role in the hierarchy"))
        .when(serverMemberService)
        .kickMember(SERVER_ID, TARGET, null, null, REQUESTER);

    mockMvc
        .perform(delete(URL).principal(PRINCIPAL))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.type").value(MemberHierarchyViolationException.PROBLEM_TYPE));
  }

  /** El 403 genérico conserva {@code about:blank}: es el que el cliente ya conoce. */
  @Test
  void shouldKeepAboutBlankOnThePlainForbidden() throws Exception {
    doThrow(new ServerAccessDeniedException("User mateo lacks the 'kick_members' permission"))
        .when(serverMemberService)
        .kickMember(SERVER_ID, TARGET, null, null, REQUESTER);

    mockMvc
        .perform(delete(URL).principal(PRINCIPAL))
        .andExpect(jsonPath("$.type").value("about:blank"));
  }

  @Test
  void shouldReturn404WhenTheTargetIsNotAMember() throws Exception {
    doThrow(
            new MemberNotFoundException(
                "User " + TARGET + " is not a member of server " + SERVER_ID))
        .when(serverMemberService)
        .kickMember(SERVER_ID, TARGET, null, null, REQUESTER);

    mockMvc
        .perform(delete(URL).principal(PRINCIPAL))
        .andExpect(status().isNotFound())
        .andExpect(
            jsonPath("$.detail")
                .value("User " + TARGET + " is not a member of server " + SERVER_ID));
  }

  @Test
  void shouldReturn409WhenTheOwnerIsTheTarget() throws Exception {
    doThrow(
            new OwnerCannotBeRemovedFromServerException(
                "The server owner cannot be kicked from the server"))
        .when(serverMemberService)
        .kickMember(SERVER_ID, TARGET, null, null, REQUESTER);

    mockMvc
        .perform(delete(URL).principal(PRINCIPAL))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.status").value(409));
  }
}
