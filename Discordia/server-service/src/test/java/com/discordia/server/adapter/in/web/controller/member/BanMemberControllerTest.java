package com.discordia.server.adapter.in.web.controller.member;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.ServerBanController;
import com.discordia.server.adapter.in.web.mapper.ServerBanResponseMapper;
import com.discordia.server.application.service.ServerBanApplicationService;
import com.discordia.server.domain.exception.member.BanNotFoundException;
import com.discordia.server.domain.exception.member.MemberAlreadyBannedException;
import com.discordia.server.domain.exception.member.MemberNotFoundException;
import com.discordia.server.domain.exception.member.OwnerCannotBeRemovedFromServerException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import java.security.Principal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ServerBanController.class)
class BanMemberControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private ServerBanApplicationService banService;

  @MockitoBean private ServerBanResponseMapper banMapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String REQUESTER = "mateo";
  private static final String TARGET = "lucia";
  private static final Principal PRINCIPAL = REQUESTER::toString;
  private static final String BAN_URL = "/api/v1/servers/" + SERVER_ID + "/bans";
  private static final String UNBAN_URL = BAN_URL + "/" + TARGET;

  @Test
  void shouldReturn204WhenTheUserIsBanned() throws Exception {
    mockMvc
        .perform(
            post(BAN_URL)
                .principal(PRINCIPAL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + TARGET + "\"}"))
        .andExpect(status().isNoContent());

    verify(banService).banMember(SERVER_ID, TARGET, null, null, REQUESTER);
  }

  @Test
  void shouldReturn422WhenTheUsernameIsMissing() throws Exception {
    mockMvc
        .perform(
            post(BAN_URL)
                .principal(PRINCIPAL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isUnprocessableContent());

    verifyNoInteractions(banService);
  }

  @Test
  void shouldReturn403WithoutTheBanPermission() throws Exception {
    doThrow(new ServerAccessDeniedException("User mateo lacks the 'ban_members' permission"))
        .when(banService)
        .banMember(SERVER_ID, TARGET, null, null, REQUESTER);

    mockMvc
        .perform(
            post(BAN_URL)
                .principal(PRINCIPAL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + TARGET + "\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.status").value(403));
  }

  @Test
  void shouldReturn404WhenTheTargetIsNotAMember() throws Exception {
    doThrow(
            new MemberNotFoundException(
                "User " + TARGET + " is not a member of server " + SERVER_ID))
        .when(banService)
        .banMember(SERVER_ID, TARGET, null, null, REQUESTER);

    mockMvc
        .perform(
            post(BAN_URL)
                .principal(PRINCIPAL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + TARGET + "\"}"))
        .andExpect(status().isNotFound());
  }

  @Test
  void shouldReturn409WhenTheUserIsAlreadyBanned() throws Exception {
    doThrow(
            new MemberAlreadyBannedException(
                "User " + TARGET + " is already banned from server " + SERVER_ID))
        .when(banService)
        .banMember(SERVER_ID, TARGET, null, null, REQUESTER);

    mockMvc
        .perform(
            post(BAN_URL)
                .principal(PRINCIPAL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + TARGET + "\"}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.status").value(409));
  }

  @Test
  void shouldReturn409WhenTheOwnerIsTheTarget() throws Exception {
    doThrow(
            new OwnerCannotBeRemovedFromServerException(
                "The server owner cannot be banned from the server"))
        .when(banService)
        .banMember(SERVER_ID, TARGET, null, null, REQUESTER);

    mockMvc
        .perform(
            post(BAN_URL)
                .principal(PRINCIPAL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + TARGET + "\"}"))
        .andExpect(status().isConflict());
  }

  @Test
  void shouldReturn204WhenTheBanIsLifted() throws Exception {
    mockMvc.perform(delete(UNBAN_URL).principal(PRINCIPAL)).andExpect(status().isNoContent());

    verify(banService).unbanMember(SERVER_ID, TARGET, REQUESTER);
  }

  @Test
  void shouldReturn404WhenTheUserIsNotBanned() throws Exception {
    doThrow(new BanNotFoundException("User " + TARGET + " is not banned from server " + SERVER_ID))
        .when(banService)
        .unbanMember(SERVER_ID, TARGET, REQUESTER);

    mockMvc
        .perform(delete(UNBAN_URL).principal(PRINCIPAL))
        .andExpect(status().isNotFound())
        .andExpect(
            jsonPath("$.detail")
                .value("User " + TARGET + " is not banned from server " + SERVER_ID));
  }

  @Test
  void shouldReturn403WhenTheRequesterCannotBan() throws Exception {
    doThrow(new ServerAccessDeniedException("Access denied"))
        .when(banService)
        .unbanMember(SERVER_ID, TARGET, REQUESTER);

    mockMvc.perform(delete(UNBAN_URL).principal(PRINCIPAL)).andExpect(status().isForbidden());
  }
}
