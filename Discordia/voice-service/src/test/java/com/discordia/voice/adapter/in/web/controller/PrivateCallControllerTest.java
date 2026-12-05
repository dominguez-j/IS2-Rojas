package com.discordia.voice.adapter.in.web.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.voice.application.port.in.PrivateCallUseCase;
import com.discordia.voice.domain.exception.CallConflictException;
import com.discordia.voice.domain.exception.CallNotFoundException;
import com.discordia.voice.domain.exception.ConversationNotFoundException;
import com.discordia.voice.domain.model.CallAccess;
import com.discordia.voice.domain.model.CallStatus;
import com.discordia.voice.domain.model.PrivateCall;
import com.discordia.voice.domain.model.VoiceAccess;
import com.discordia.voice.security.JwtConfiguration;
import com.discordia.voice.security.SecurityConfig;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@WebMvcTest(PrivateCallController.class)
@Import({SecurityConfig.class, JwtConfiguration.class})
class PrivateCallControllerTest {

  private static final UUID CALL = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
  private static final UUID DM = UUID.fromString("00000000-0000-0000-0000-0000000000d1");
  private static final Instant CREATED = Instant.parse("2026-11-13T13:00:00Z");
  private static final String CALLS = "/api/v1/voice/calls";
  private static final String CALL_URL = CALLS + "/{callId}";
  private static final String START_BODY = "{\"conversationId\":\"" + DM + "\",\"video\":true}";

  @Autowired private MockMvc mockMvc;

  @MockitoBean private PrivateCallUseCase calls;

  @MockitoBean private StringRedisTemplate redis;

  @Test
  void startReturns201WithTheCallAndTheRoomAccess() throws Exception {
    when(calls.start(DM, true, "santi", "user-jwt"))
        .thenReturn(new CallAccess(ringing(), new VoiceAccess("wss://lk", "room-token")));

    mockMvc
        .perform(
            post(CALLS).with(santi()).contentType(MediaType.APPLICATION_JSON).content(START_BODY))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.url").value("wss://lk"))
        .andExpect(jsonPath("$.token").value("room-token"))
        .andExpect(jsonPath("$.call.callId").value(CALL.toString()))
        .andExpect(jsonPath("$.call.conversationId").value(DM.toString()))
        .andExpect(jsonPath("$.call.caller").value("santi"))
        .andExpect(jsonPath("$.call.callee").value("ana"))
        .andExpect(jsonPath("$.call.status").value("RINGING"))
        .andExpect(jsonPath("$.call.video").value(true))
        .andExpect(jsonPath("$.call.createdAt").value("2026-11-13T13:00:00Z"));
  }

  @Test
  void startWithoutConversationIs400() throws Exception {
    mockMvc
        .perform(
            post(CALLS)
                .with(santi())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"video\":false}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void startWhileBusyIs409() throws Exception {
    when(calls.start(any(), anyBoolean(), anyString(), anyString()))
        .thenThrow(new CallConflictException("busy"));

    mockMvc
        .perform(
            post(CALLS).with(santi()).contentType(MediaType.APPLICATION_JSON).content(START_BODY))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value("busy"));
  }

  @Test
  void startInUnknownConversationIs404() throws Exception {
    when(calls.start(any(), anyBoolean(), anyString(), anyString()))
        .thenThrow(new ConversationNotFoundException("Conversation not found"));

    mockMvc
        .perform(
            post(CALLS).with(santi()).contentType(MediaType.APPLICATION_JSON).content(START_BODY))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.detail").value("Conversation not found"));
  }

  @Test
  void incomingListsRingingCallsForTheUser() throws Exception {
    when(calls.incoming("santi")).thenReturn(List.of(ringing()));

    mockMvc
        .perform(get(CALLS + "/incoming").with(santi()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].callId").value(CALL.toString()))
        .andExpect(jsonPath("$.items[0].status").value("RINGING"));
  }

  @Test
  void incomingIsEmptyWhenThereIsNoCall() throws Exception {
    when(calls.incoming("santi")).thenReturn(List.of());

    mockMvc
        .perform(get(CALLS + "/incoming").with(santi()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items").isEmpty());
  }

  @Test
  void currentReturnsTheOpenCall() throws Exception {
    when(calls.current("santi")).thenReturn(Optional.of(ringing()));

    mockMvc
        .perform(get(CALLS + "/current").with(santi()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.callId").value(CALL.toString()))
        .andExpect(jsonPath("$.caller").value("santi"));
  }

  @Test
  void currentWithoutCallIs204WithoutBody() throws Exception {
    when(calls.current("santi")).thenReturn(Optional.empty());

    mockMvc
        .perform(get(CALLS + "/current").with(santi()))
        .andExpect(status().isNoContent())
        .andExpect(content().string(""));
  }

  @Test
  void getReturnsTheCall() throws Exception {
    when(calls.get(CALL, "santi")).thenReturn(ringing());

    mockMvc
        .perform(get(CALL_URL, CALL).with(santi()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.callId").value(CALL.toString()));
  }

  @Test
  void getForAStrangerIs404() throws Exception {
    when(calls.get(any(), anyString())).thenThrow(new CallNotFoundException("Call not found"));

    mockMvc
        .perform(get(CALL_URL, CALL).with(santi()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.detail").value("Call not found"));
  }

  @Test
  void acceptReturnsTheActiveCallAndRoomAccess() throws Exception {
    when(calls.accept(CALL, "santi"))
        .thenReturn(new CallAccess(active(), new VoiceAccess("wss://lk", "room-token")));

    mockMvc
        .perform(post(CALL_URL + "/accept", CALL).with(santi()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.url").value("wss://lk"))
        .andExpect(jsonPath("$.token").value("room-token"))
        .andExpect(jsonPath("$.call.status").value("ACTIVE"));
  }

  @Test
  void acceptingANotRingingCallIs409() throws Exception {
    when(calls.accept(any(), anyString())).thenThrow(new CallConflictException("not ringing"));

    mockMvc
        .perform(post(CALL_URL + "/accept", CALL).with(santi()))
        .andExpect(status().isConflict());
  }

  @Test
  void rejectReturnsTheRejectedCall() throws Exception {
    when(calls.reject(CALL, "santi")).thenReturn(withStatus(CallStatus.REJECTED));

    mockMvc
        .perform(post(CALL_URL + "/reject", CALL).with(santi()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("REJECTED"));
  }

  @Test
  void endReturnsTheEndedCall() throws Exception {
    when(calls.end(CALL, "santi")).thenReturn(withStatus(CallStatus.ENDED));

    mockMvc
        .perform(post(CALL_URL + "/end", CALL).with(santi()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("ENDED"));
  }

  @Test
  void requestsWithoutTokenAre401() throws Exception {
    mockMvc.perform(get(CALLS + "/current")).andExpect(status().isUnauthorized());
  }

  private static PrivateCall ringing() {
    return new PrivateCall(CALL, DM, "santi", "ana", CallStatus.RINGING, true, CREATED);
  }

  private static PrivateCall active() {
    return withStatus(CallStatus.ACTIVE);
  }

  private static PrivateCall withStatus(CallStatus status) {
    return ringing().withStatus(status);
  }

  private static RequestPostProcessor santi() {
    return jwt().jwt(token -> token.subject("santi").tokenValue("user-jwt"));
  }
}
