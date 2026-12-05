package com.discordia.server.adapter.in.web.controller.channel;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.InternalChannelMentionTargetsController;
import com.discordia.server.application.port.in.channel.ListChannelMentionTargetsUseCase;
import com.discordia.server.application.result.channel.ChannelMentionTargets;
import com.discordia.server.application.result.channel.MentionTarget;
import com.discordia.server.domain.exception.InvalidUsernameException;
import com.discordia.server.domain.exception.channel.ChannelNotFoundException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.security.InternalServiceAuthenticationFilter;
import com.discordia.server.security.SecurityConfig;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(InternalChannelMentionTargetsController.class)
@Import({SecurityConfig.class, InternalServiceAuthenticationFilter.class})
@ImportAutoConfiguration({
  ServletWebSecurityAutoConfiguration.class,
  SecurityFilterAutoConfiguration.class
})
class InternalChannelMentionTargetsControllerTest {

  private static final String INTERNAL_SECRET = "test-internal-service-secret-change-me-32bytes";
  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000300");
  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

  @Autowired private MockMvc mockMvc;

  @MockitoBean private ListChannelMentionTargetsUseCase useCase;

  @MockitoBean private JwtDecoder jwtDecoder;

  @Test
  void returnsTheMentionTargetsWithTheInternalCredential() throws Exception {
    when(useCase.execute(any()))
        .thenReturn(
            new ChannelMentionTargets(
                CHANNEL_ID,
                SERVER_ID,
                true,
                List.of("Moderador", "Staff Senior"),
                List.of(
                    new MentionTarget("lucia", List.of("Moderador", "Staff Senior")),
                    new MentionTarget("mateo", List.of("Moderador")))));

    mockMvc
        .perform(
            get("/internal/servers/channels/{channelId}/mention-targets", CHANNEL_ID)
                .header("Authorization", "Internal " + INTERNAL_SECRET)
                .param("username", "lucia"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.channelId").value(CHANNEL_ID.toString()))
        .andExpect(jsonPath("$.serverId").value(SERVER_ID.toString()))
        .andExpect(jsonPath("$.canMentionEveryone").value(true))
        .andExpect(jsonPath("$.roles[0]").value("Moderador"))
        .andExpect(jsonPath("$.roles[1]").value("Staff Senior"))
        .andExpect(jsonPath("$.members[0].username").value("lucia"))
        .andExpect(jsonPath("$.members[0].roles[0]").value("Moderador"))
        .andExpect(jsonPath("$.members[1].username").value("mateo"));
  }

  @Test
  void rejectsRequestsWithoutTheInternalCredential() throws Exception {
    mockMvc
        .perform(
            get("/internal/servers/channels/{channelId}/mention-targets", CHANNEL_ID)
                .param("username", "lucia"))
        .andExpect(status().isUnauthorized());
    verifyNoInteractions(useCase);
  }

  @Test
  void translatesAUserWithoutChannelAccessToForbidden() throws Exception {
    when(useCase.execute(any()))
        .thenThrow(new ServerAccessDeniedException("User lucia cannot view channel " + CHANNEL_ID));

    mockMvc
        .perform(
            get("/internal/servers/channels/{channelId}/mention-targets", CHANNEL_ID)
                .header("Authorization", "Internal " + INTERNAL_SECRET)
                .param("username", "lucia"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.status").value(403));
  }

  @Test
  void translatesAMissingChannelToNotFound() throws Exception {
    when(useCase.execute(any()))
        .thenThrow(new ChannelNotFoundException("Channel not found with id " + CHANNEL_ID));

    mockMvc
        .perform(
            get("/internal/servers/channels/{channelId}/mention-targets", CHANNEL_ID)
                .header("Authorization", "Internal " + INTERNAL_SECRET)
                .param("username", "lucia"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.status").value(404))
        .andExpect(jsonPath("$.detail").value("Channel not found with id " + CHANNEL_ID));
  }

  @Test
  void translatesAnInvalidUsernameToUnprocessableContent() throws Exception {
    when(useCase.execute(any())).thenThrow(new InvalidUsernameException("Invalid username length"));

    mockMvc
        .perform(
            get("/internal/servers/channels/{channelId}/mention-targets", CHANNEL_ID)
                .header("Authorization", "Internal " + INTERNAL_SECRET)
                .param("username", "x"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.status").value(422));
  }
}
