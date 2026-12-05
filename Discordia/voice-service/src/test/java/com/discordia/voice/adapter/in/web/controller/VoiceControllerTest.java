package com.discordia.voice.adapter.in.web.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.voice.application.port.in.JoinVoiceChannelUseCase;
import com.discordia.voice.application.port.in.ListVoiceParticipantsUseCase;
import com.discordia.voice.domain.exception.NotServerMemberException;
import com.discordia.voice.domain.exception.UpstreamUnavailableException;
import com.discordia.voice.domain.exception.VoiceChannelNotFoundException;
import com.discordia.voice.domain.model.VoiceAccess;
import com.discordia.voice.domain.model.VoiceParticipant;
import com.discordia.voice.security.JwtConfiguration;
import com.discordia.voice.security.SecurityConfig;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@WebMvcTest(VoiceController.class)
@Import({SecurityConfig.class, JwtConfiguration.class})
class VoiceControllerTest {

  private static final UUID SERVER = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID LOBBY = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final String TOKEN_URL = "/api/v1/voice/servers/{serverId}/channels/{id}/token";
  private static final String PARTICIPANTS_URL = "/api/v1/voice/servers/{serverId}/participants";

  @Autowired private MockMvc mockMvc;

  @MockitoBean private JoinVoiceChannelUseCase joinVoiceChannel;

  @MockitoBean private ListVoiceParticipantsUseCase listVoiceParticipants;

  @MockitoBean private StringRedisTemplate redis;

  @Test
  void joinReturnsLiveKitUrlAndToken() throws Exception {
    when(joinVoiceChannel.join(SERVER, LOBBY, "santi", "user-jwt"))
        .thenReturn(new VoiceAccess("wss://lk", "room-token"));

    mockMvc
        .perform(post(TOKEN_URL, SERVER, LOBBY).with(santi()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.url").value("wss://lk"))
        .andExpect(jsonPath("$.token").value("room-token"));
  }

  @Test
  void joinUnknownChannelIs404() throws Exception {
    when(joinVoiceChannel.join(any(), any(), any(), any()))
        .thenThrow(new VoiceChannelNotFoundException("Voice channel not found"));

    mockMvc
        .perform(post(TOKEN_URL, SERVER, LOBBY).with(santi()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.detail").value("Voice channel not found"));
  }

  @Test
  void joinWithoutMembershipIs403() throws Exception {
    when(joinVoiceChannel.join(any(), any(), any(), any()))
        .thenThrow(new NotServerMemberException("not a member"));

    mockMvc.perform(post(TOKEN_URL, SERVER, LOBBY).with(santi())).andExpect(status().isForbidden());
  }

  @Test
  void participantsAreListedPerVoiceChannel() throws Exception {
    var byChannel = new LinkedHashMap<UUID, List<VoiceParticipant>>();
    byChannel.put(LOBBY, List.of(new VoiceParticipant("ana", true, true, true, false)));
    when(listVoiceParticipants.participants(SERVER, "user-jwt")).thenReturn(byChannel);

    mockMvc
        .perform(get(PARTICIPANTS_URL, SERVER).with(santi()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.channels[0].channelId").value(LOBBY.toString()))
        .andExpect(jsonPath("$.channels[0].participants[0].username").value("ana"))
        .andExpect(jsonPath("$.channels[0].participants[0].muted").value(true))
        .andExpect(jsonPath("$.channels[0].participants[0].deafened").value(true))
        .andExpect(jsonPath("$.channels[0].participants[0].camera").value(true))
        .andExpect(jsonPath("$.channels[0].participants[0].screenSharing").value(false));
  }

  @Test
  void upstreamFailuresAre502() throws Exception {
    when(listVoiceParticipants.participants(any(), any()))
        .thenThrow(new UpstreamUnavailableException("LiveKit unreachable", null));

    mockMvc.perform(get(PARTICIPANTS_URL, SERVER).with(santi())).andExpect(status().isBadGateway());
  }

  @Test
  void requestsWithoutTokenAre401() throws Exception {
    mockMvc.perform(get(PARTICIPANTS_URL, SERVER)).andExpect(status().isUnauthorized());
  }

  private static RequestPostProcessor santi() {
    return jwt().jwt(token -> token.subject("santi").tokenValue("user-jwt"));
  }
}
