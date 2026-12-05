package com.discordia.server.adapter.in.web.controller.channel;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.InternalVisibleChannelsController;
import com.discordia.server.application.port.in.channel.ListVisibleChannelsUseCase;
import com.discordia.server.application.result.channel.VisibleChannel;
import com.discordia.server.domain.exception.InvalidUsernameException;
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

@WebMvcTest(InternalVisibleChannelsController.class)
@Import({SecurityConfig.class, InternalServiceAuthenticationFilter.class})
@ImportAutoConfiguration({
  ServletWebSecurityAutoConfiguration.class,
  SecurityFilterAutoConfiguration.class
})
class InternalVisibleChannelsControllerTest {

  private static final String INTERNAL_SECRET = "test-internal-service-secret-change-me-32bytes";
  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000300");
  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

  @Autowired private MockMvc mockMvc;

  @MockitoBean private ListVisibleChannelsUseCase listVisibleChannelsUseCase;

  @MockitoBean private JwtDecoder jwtDecoder;

  @Test
  void returnsTheVisibleChannelsWithTheInternalCredential() throws Exception {
    when(listVisibleChannelsUseCase.execute(any()))
        .thenReturn(List.of(new VisibleChannel(CHANNEL_ID, SERVER_ID)));

    mockMvc
        .perform(
            get("/internal/servers/users/{username}/channels", "lucia")
                .header("Authorization", "Internal " + INTERNAL_SECRET))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].channelId").value(CHANNEL_ID.toString()))
        .andExpect(jsonPath("$[0].serverId").value(SERVER_ID.toString()));
  }

  @Test
  void rejectsRequestsWithoutTheInternalCredential() throws Exception {
    mockMvc
        .perform(get("/internal/servers/users/{username}/channels", "lucia"))
        .andExpect(status().isUnauthorized());
    verifyNoInteractions(listVisibleChannelsUseCase);
  }

  @Test
  void translatesAnInvalidUsernameToUnprocessableContent() throws Exception {
    when(listVisibleChannelsUseCase.execute(any()))
        .thenThrow(new InvalidUsernameException("Invalid username length"));

    mockMvc
        .perform(
            get("/internal/servers/users/{username}/channels", "x")
                .header("Authorization", "Internal " + INTERNAL_SECRET))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.status").value(422));
  }
}
