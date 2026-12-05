package com.discordia.server.adapter.in.web.controller.channel;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.InternalChannelAuthorizationController;
import com.discordia.server.application.port.in.channel.GetChannelAuthorizationUseCase;
import com.discordia.server.application.result.channel.ChannelAuthorization;
import com.discordia.server.domain.exception.channel.ChannelNotFoundException;
import com.discordia.server.domain.model.Channel.ChannelType;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.security.InternalServiceAuthenticationFilter;
import com.discordia.server.security.SecurityConfig;
import java.util.List;
import java.util.Set;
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

@WebMvcTest(InternalChannelAuthorizationController.class)
@Import({SecurityConfig.class, InternalServiceAuthenticationFilter.class})
@ImportAutoConfiguration({
  ServletWebSecurityAutoConfiguration.class,
  SecurityFilterAutoConfiguration.class
})
class InternalChannelAuthorizationControllerTest {

  private static final String INTERNAL_SECRET = "test-internal-service-secret-change-me-32bytes";
  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000300");
  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

  @Autowired private MockMvc mockMvc;

  @MockitoBean private GetChannelAuthorizationUseCase getChannelAuthorizationUseCase;

  @MockitoBean private JwtDecoder jwtDecoder;

  @Test
  void returnsChannelAuthorizationWithTheInternalCredential() throws Exception {
    when(getChannelAuthorizationUseCase.execute(any()))
        .thenReturn(
            new ChannelAuthorization(
                CHANNEL_ID,
                SERVER_ID,
                ChannelType.TEXT,
                Set.of(Permission.VIEW_CHANNELS, Permission.SEND_MESSAGES),
                List.of("insulto", "spam")));

    mockMvc
        .perform(
            get("/internal/servers/channels/{channelId}/authorization", CHANNEL_ID)
                .header("Authorization", "Internal " + INTERNAL_SECRET)
                .param("username", "lucia"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.channelId").value(CHANNEL_ID.toString()))
        .andExpect(jsonPath("$.serverId").value(SERVER_ID.toString()))
        .andExpect(jsonPath("$.type").value("TEXT"))
        .andExpect(jsonPath("$.permissions[0]").value("send_messages"))
        .andExpect(jsonPath("$.permissions[1]").value("view_channels"))
        .andExpect(jsonPath("$.blockedWords[0]").value("insulto"))
        .andExpect(jsonPath("$.blockedWords[1]").value("spam"));
  }

  @Test
  void rejectsRequestsWithoutTheInternalCredential() throws Exception {
    mockMvc
        .perform(
            get("/internal/servers/channels/{channelId}/authorization", CHANNEL_ID)
                .param("username", "lucia"))
        .andExpect(status().isUnauthorized());
    verifyNoInteractions(getChannelAuthorizationUseCase);
  }

  @Test
  void rejectsRequestsWithAWrongCredential() throws Exception {
    mockMvc
        .perform(
            get("/internal/servers/channels/{channelId}/authorization", CHANNEL_ID)
                .header("Authorization", "Internal wrong-secret-wrong-secret-wrong-secret")
                .param("username", "lucia"))
        .andExpect(status().isUnauthorized());
    verifyNoInteractions(getChannelAuthorizationUseCase);
  }

  @Test
  void translatesAMissingChannelToNotFound() throws Exception {
    when(getChannelAuthorizationUseCase.execute(any()))
        .thenThrow(new ChannelNotFoundException("Channel not found with id " + CHANNEL_ID));

    mockMvc
        .perform(
            get("/internal/servers/channels/{channelId}/authorization", CHANNEL_ID)
                .header("Authorization", "Internal " + INTERNAL_SECRET)
                .param("username", "lucia"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.status").value(404))
        .andExpect(jsonPath("$.detail").value("Channel not found with id " + CHANNEL_ID));
  }
}
