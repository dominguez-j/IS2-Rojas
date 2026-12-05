package com.discordia.server.adapter.in.web.controller.moderation;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.ServerBlockedWordsController;
import com.discordia.server.application.service.BlockedWordsApplicationService;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.model.ServerBlockedWord;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ServerBlockedWordsController.class)
class ServerBlockedWordsControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private BlockedWordsApplicationService blockedWordsService;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String REQUESTER = "mateo";
  private static final Principal PRINCIPAL = REQUESTER::toString;
  private static final String URL = "/api/v1/servers/" + SERVER_ID + "/blocked-words";

  @Test
  void shouldListTheBlockedWords() throws Exception {
    when(blockedWordsService.list(SERVER_ID, REQUESTER))
        .thenReturn(
            List.of(
                ServerBlockedWord.of(SERVER_ID, "insulto"),
                ServerBlockedWord.of(SERVER_ID, "spam")));

    mockMvc
        .perform(get(URL).principal(PRINCIPAL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.words[0]").value("insulto"))
        .andExpect(jsonPath("$.words[1]").value("spam"));
  }

  @Test
  void shouldReplaceTheBlockedWords() throws Exception {
    when(blockedWordsService.update(SERVER_ID, List.of("insulto"), REQUESTER))
        .thenReturn(List.of(ServerBlockedWord.of(SERVER_ID, "insulto")));

    mockMvc
        .perform(
            put(URL)
                .principal(PRINCIPAL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"words\":[\"insulto\"]}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.words[0]").value("insulto"));

    verify(blockedWordsService).update(SERVER_ID, List.of("insulto"), REQUESTER);
  }

  @Test
  void shouldRejectAWordWithSpacesOrNonLetters() throws Exception {
    mockMvc
        .perform(
            put(URL)
                .principal(PRINCIPAL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"words\":[\"mala palabra\"]}"))
        .andExpect(status().isUnprocessableContent());

    verifyNoInteractions(blockedWordsService);
  }

  @Test
  void shouldReturn403WithoutTheManageMessagesPermission() throws Exception {
    doThrow(new ServerAccessDeniedException("Access denied"))
        .when(blockedWordsService)
        .list(SERVER_ID, REQUESTER);

    mockMvc
        .perform(get(URL).principal(PRINCIPAL))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.status").value(403));
  }
}
