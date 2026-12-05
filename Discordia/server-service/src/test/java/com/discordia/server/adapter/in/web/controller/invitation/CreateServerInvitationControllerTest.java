package com.discordia.server.adapter.in.web.controller.invitation;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.ServerInvitationController;
import com.discordia.server.adapter.in.web.mapper.ServerInvitationResponseMapperImpl;
import com.discordia.server.adapter.in.web.mapper.ServerMemberResponseMapper;
import com.discordia.server.application.command.invitation.GenerateServerInvitationCommand;
import com.discordia.server.application.command.invitation.ListActiveServerInvitationsCommand;
import com.discordia.server.application.command.invitation.RevokeServerInvitationCommand;
import com.discordia.server.application.port.in.invitation.GenerateServerInvitationUseCase;
import com.discordia.server.application.port.in.invitation.ListActiveServerInvitationsUseCase;
import com.discordia.server.application.port.in.invitation.RevokeServerInvitationUseCase;
import com.discordia.server.application.port.in.member.JoinServerByInvitationUseCase;
import com.discordia.server.application.result.invitation.GeneratedServerInvitation;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.ServerInvitation;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ServerInvitationController.class)
@Import(ServerInvitationResponseMapperImpl.class)
class CreateServerInvitationControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private GenerateServerInvitationUseCase generateInvitation;

  @MockitoBean private ListActiveServerInvitationsUseCase listInvitations;

  @MockitoBean private RevokeServerInvitationUseCase revokeInvitation;

  @MockitoBean private JoinServerByInvitationUseCase joinServer;

  @MockitoBean private ServerMemberResponseMapper memberMapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String USERNAME = "username";
  private static final Principal PRINCIPAL = USERNAME::toString;
  private static final String URL = "/api/v1/servers/" + SERVER_ID + "/invitations";
  private static final Instant NOW = Instant.parse("2026-10-05T12:00:00Z");

  @Test
  void shouldReturn201WithTokenAndLimits() throws Exception {
    var invitation =
        new ServerInvitation(
            UUID.randomUUID(),
            SERVER_ID,
            "hash",
            USERNAME,
            NOW,
            NOW.plusSeconds(3600),
            10,
            0,
            null);
    when(generateInvitation.execute(
            new GenerateServerInvitationCommand(SERVER_ID, USERNAME, 3600L, 10)))
        .thenReturn(new GeneratedServerInvitation("token", invitation));

    mockMvc
        .perform(
            post(URL)
                .principal(PRINCIPAL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"maxAgeSeconds\":3600,\"maxUses\":10}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.token").value("token"))
        .andExpect(jsonPath("$.serverId").value(SERVER_ID.toString()))
        .andExpect(jsonPath("$.createdBy").value(USERNAME))
        .andExpect(jsonPath("$.maxUses").value(10))
        .andExpect(jsonPath("$.expiresAt").exists())
        .andExpect(jsonPath("$.tokenHash").doesNotExist());
  }

  @Test
  void shouldAcceptRequestWithoutBody() throws Exception {
    var invitation =
        new ServerInvitation(
            UUID.randomUUID(), SERVER_ID, "hash", USERNAME, NOW, null, null, 0, null);
    when(generateInvitation.execute(any()))
        .thenReturn(new GeneratedServerInvitation("token", invitation));

    mockMvc.perform(post(URL).principal(PRINCIPAL)).andExpect(status().isCreated());

    verify(generateInvitation)
        .execute(new GenerateServerInvitationCommand(SERVER_ID, USERNAME, null, null));
  }

  @Test
  void shouldReturn422WhenLimitsAreOutOfRange() throws Exception {
    mockMvc
        .perform(
            post(URL)
                .principal(PRINCIPAL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"maxAgeSeconds\":-1,\"maxUses\":1000}"))
        .andExpect(status().isUnprocessableContent());

    verifyNoInteractions(generateInvitation);
  }

  @Test
  void shouldReturn403WhenUserIsNotMember() throws Exception {
    when(generateInvitation.execute(any()))
        .thenThrow(new ServerAccessDeniedException("Only members can create invitations"));

    mockMvc
        .perform(post(URL).principal(PRINCIPAL))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.status").value(403));
  }

  @Test
  void shouldReturn404WhenServerNotFound() throws Exception {
    when(generateInvitation.execute(any()))
        .thenThrow(new ServerNotFoundException("Server not found with id " + SERVER_ID));

    mockMvc
        .perform(post(URL).principal(PRINCIPAL))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.detail").value("Server not found with id " + SERVER_ID));
  }

  @Test
  void shouldListActiveInvitationsWithoutSecrets() throws Exception {
    UUID invitationId = UUID.randomUUID();
    var invitation =
        new ServerInvitation(
            invitationId, SERVER_ID, "secret-hash", USERNAME, NOW, null, 10, 2, null);
    when(listInvitations.execute(new ListActiveServerInvitationsCommand(SERVER_ID, USERNAME)))
        .thenReturn(List.of(invitation));

    mockMvc
        .perform(get(URL).principal(PRINCIPAL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].invitationId").value(invitationId.toString()))
        .andExpect(jsonPath("$[0].useCount").value(2))
        .andExpect(jsonPath("$[0].token").doesNotExist())
        .andExpect(jsonPath("$[0].tokenHash").doesNotExist());
  }

  @Test
  void shouldRevokeInvitation() throws Exception {
    UUID invitationId = UUID.randomUUID();

    mockMvc
        .perform(delete(URL + "/" + invitationId).principal(PRINCIPAL))
        .andExpect(status().isNoContent());

    verify(revokeInvitation)
        .execute(new RevokeServerInvitationCommand(SERVER_ID, invitationId, USERNAME));
  }
}
