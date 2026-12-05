package com.discordia.server.adapter.in.web.controller.moderation;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.ServerAuditLogController;
import com.discordia.server.adapter.in.web.dto.moderation.ModerationAuditEntryResponse;
import com.discordia.server.adapter.in.web.mapper.ModerationAuditEntryResponseMapper;
import com.discordia.server.application.service.ModerationAuditApplicationService;
import com.discordia.server.domain.exception.moderation.AuditLogUnavailableException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ServerAuditLogController.class)
class ServerAuditLogControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private ModerationAuditApplicationService auditService;

  @MockitoBean private ModerationAuditEntryResponseMapper auditMapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000700");
  private static final String REQUESTER = "mateo";
  private static final Principal PRINCIPAL = REQUESTER::toString;
  private static final String URL = "/api/v1/servers/" + SERVER_ID + "/audit-log";
  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");

  @Test
  void shouldReturn200WithTheAuditLog() throws Exception {
    ModerationAuditEntry entry =
        ModerationAuditEntry.of(SERVER_ID, REQUESTER, ModerationAction.MUTE, "lucia", NOW);
    when(auditService.list(SERVER_ID, null, 100, REQUESTER)).thenReturn(List.of(entry));
    when(auditMapper.toResponse(entry))
        .thenReturn(
            new ModerationAuditEntryResponse(
                1L, "mute", REQUESTER, "lucia", null, NOW, "spam", null, null, null, null, null,
                null, null, null, null, null, null, null, null, null));

    mockMvc
        .perform(get(URL).principal(PRINCIPAL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$").isArray())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].entryId").value(1))
        .andExpect(jsonPath("$[0].action").value("mute"))
        .andExpect(jsonPath("$[0].actor").value(REQUESTER))
        .andExpect(jsonPath("$[0].target").value("lucia"))
        .andExpect(jsonPath("$[0].reason").value("spam"))
        .andExpect(jsonPath("$[0].createdAt").value(NOW.toString()));
  }

  @Test
  void shouldReturn200WithAnEmptyListWhenThereAreNoEntries() throws Exception {
    when(auditService.list(SERVER_ID, null, 100, REQUESTER)).thenReturn(List.of());

    mockMvc
        .perform(get(URL).principal(PRINCIPAL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$").isArray())
        .andExpect(jsonPath("$.length()").value(0));
  }

  @Test
  void shouldReturn403WithoutTheViewAuditLogPermission() throws Exception {
    doThrow(new ServerAccessDeniedException("view_audit_log"))
        .when(auditService)
        .list(SERVER_ID, null, 100, REQUESTER);

    mockMvc.perform(get(URL).principal(PRINCIPAL)).andExpect(status().isForbidden());

    verifyNoInteractions(auditMapper);
  }

  @Test
  void shouldReturn404WhenTheServerDoesNotExist() throws Exception {
    when(auditService.list(SERVER_ID, null, 100, REQUESTER))
        .thenThrow(new ServerNotFoundException("Server not found with id " + SERVER_ID));

    mockMvc.perform(get(URL).principal(PRINCIPAL)).andExpect(status().isNotFound());

    verifyNoInteractions(auditMapper);
  }

  @Test
  void shouldPassTheCursorAndLimitToTheService() throws Exception {
    when(auditService.list(SERVER_ID, 1_700_000_000_000_000_000L, 20, REQUESTER))
        .thenReturn(List.of());

    mockMvc
        .perform(
            get(URL)
                .param("before", "1700000000000000000")
                .param("limit", "20")
                .principal(PRINCIPAL))
        .andExpect(status().isOk());
  }

  @Test
  void shouldReturn422WhenTheLimitIsOutOfRange() throws Exception {
    mockMvc
        .perform(get(URL).param("limit", "501").principal(PRINCIPAL))
        .andExpect(status().isUnprocessableContent());
    mockMvc
        .perform(get(URL).param("limit", "0").principal(PRINCIPAL))
        .andExpect(status().isUnprocessableContent());

    verifyNoInteractions(auditService);
  }

  @Test
  void shouldReturn422WhenTheCursorIsNotPositive() throws Exception {
    mockMvc
        .perform(get(URL).param("before", "-1").principal(PRINCIPAL))
        .andExpect(status().isUnprocessableContent());

    verifyNoInteractions(auditService);
  }

  @Test
  void shouldReturn503WhenTheAuditLogIsUnavailable() throws Exception {
    when(auditService.list(SERVER_ID, null, 100, REQUESTER))
        .thenThrow(new AuditLogUnavailableException("Loki audit query failed with HTTP 500"));

    mockMvc
        .perform(get(URL).principal(PRINCIPAL))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.detail").value("Audit log is temporarily unavailable"));
  }
}
