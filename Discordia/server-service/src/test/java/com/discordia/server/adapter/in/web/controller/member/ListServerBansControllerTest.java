package com.discordia.server.adapter.in.web.controller.member;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.ServerBanController;
import com.discordia.server.adapter.in.web.dto.member.ServerBanResponse;
import com.discordia.server.adapter.in.web.mapper.ServerBanResponseMapper;
import com.discordia.server.application.service.ServerBanApplicationService;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.ServerBan;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ServerBanController.class)
class ListServerBansControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private ServerBanApplicationService banService;

  @MockitoBean private ServerBanResponseMapper banMapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000700");
  private static final String REQUESTER = "mateo";
  private static final String BANNED = "lucia";
  private static final Principal PRINCIPAL = REQUESTER::toString;
  private static final Instant BANNED_AT = Instant.parse("2026-10-06T12:00:00Z");
  private static final String URL = "/api/v1/servers/" + SERVER_ID + "/bans";

  @Test
  void shouldReturn200WithTheBansOfTheServer() throws Exception {
    ServerBan ban = ServerBan.of(SERVER_ID, BANNED, REQUESTER, BANNED_AT);
    when(banService.listBans(SERVER_ID, REQUESTER)).thenReturn(List.of(ban));
    when(banMapper.toResponse(ban))
        .thenReturn(new ServerBanResponse(SERVER_ID, BANNED, REQUESTER, BANNED_AT));

    mockMvc
        .perform(get(URL).principal(PRINCIPAL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$").isArray())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].username").value(BANNED))
        .andExpect(jsonPath("$[0].bannedBy").value(REQUESTER))
        .andExpect(jsonPath("$[0].bannedAt").value(BANNED_AT.toString()));
  }

  @Test
  void shouldReturn200WithAnEmptyListWhenNobodyIsBanned() throws Exception {
    when(banService.listBans(SERVER_ID, REQUESTER)).thenReturn(List.of());

    mockMvc
        .perform(get(URL).principal(PRINCIPAL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$").isArray())
        .andExpect(jsonPath("$.length()").value(0));
  }

  @Test
  void shouldReturn403WithoutTheBanPermission() throws Exception {
    doThrow(new ServerAccessDeniedException("ban_members"))
        .when(banService)
        .listBans(SERVER_ID, REQUESTER);

    mockMvc.perform(get(URL).principal(PRINCIPAL)).andExpect(status().isForbidden());

    verifyNoInteractions(banMapper);
  }

  @Test
  void shouldReturn404WhenTheServerDoesNotExist() throws Exception {
    when(banService.listBans(SERVER_ID, REQUESTER))
        .thenThrow(new ServerNotFoundException("Server not found with id " + SERVER_ID));

    mockMvc.perform(get(URL).principal(PRINCIPAL)).andExpect(status().isNotFound());

    verifyNoInteractions(banMapper);
  }
}
