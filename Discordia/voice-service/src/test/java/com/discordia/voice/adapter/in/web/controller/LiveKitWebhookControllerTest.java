package com.discordia.voice.adapter.in.web.controller;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.voice.application.port.in.VoiceRoomActivityUseCase;
import com.discordia.voice.configuration.LiveKitWebhookConfiguration;
import com.discordia.voice.security.JwtConfiguration;
import com.discordia.voice.security.SecurityConfig;
import io.livekit.server.AccessToken;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(LiveKitWebhookController.class)
@Import({SecurityConfig.class, JwtConfiguration.class, LiveKitWebhookConfiguration.class})
@TestPropertySource(
    properties = {"livekit.api-key=test-key", "livekit.api-secret=test-secret-0123456789abcdef"})
class LiveKitWebhookControllerTest {

  private static final String ROOM =
      "00000000-0000-0000-0000-000000000001:" + "00000000-0000-0000-0000-000000000002";
  private static final MediaType WEBHOOK_JSON =
      MediaType.parseMediaType("application/webhook+json");

  @Autowired private MockMvc mockMvc;

  @MockitoBean private VoiceRoomActivityUseCase roomActivity;

  @MockitoBean private StringRedisTemplate redis;

  @Test
  void aSignedParticipantEventNotifiesTheRoomWithoutAUserToken() throws Exception {
    String body = event("participant_joined");

    mockMvc
        .perform(webhook(body, sign(body, "test-key", "test-secret-0123456789abcdef")))
        .andExpect(status().isOk());

    verify(roomActivity).participantsChanged(ROOM);
  }

  @Test
  void leavingAndClosingTheRoomAlsoNotify() throws Exception {
    for (String type :
        new String[] {"participant_left", "participant_connection_aborted", "room_finished"}) {
      String body = event(type);
      mockMvc
          .perform(webhook(body, sign(body, "test-key", "test-secret-0123456789abcdef")))
          .andExpect(status().isOk());
    }

    verify(roomActivity, org.mockito.Mockito.times(3)).participantsChanged(ROOM);
  }

  @Test
  void publishingTheMicrophoneIsIgnoredBecauseJoiningAlreadyNotifies() throws Exception {
    String body = trackEvent("track_published", "MICROPHONE");

    mockMvc
        .perform(webhook(body, sign(body, "test-key", "test-secret-0123456789abcdef")))
        .andExpect(status().isOk());

    verify(roomActivity, never()).participantsChanged(anyString());
  }

  @Test
  void cameraAndScreenShareNotifySoOthersSeeTheIndicators() throws Exception {
    for (String[] change :
        new String[][] {
          {"track_published", "CAMERA"},
          {"track_unpublished", "CAMERA"},
          {"track_published", "SCREEN_SHARE"},
          {"track_unpublished", "SCREEN_SHARE"}
        }) {
      String body = trackEvent(change[0], change[1]);
      mockMvc
          .perform(webhook(body, sign(body, "test-key", "test-secret-0123456789abcdef")))
          .andExpect(status().isOk());
    }

    verify(roomActivity, org.mockito.Mockito.times(4)).participantsChanged(ROOM);
  }

  @Test
  void aWrongSignatureIsRejected() throws Exception {
    String body = event("participant_joined");

    mockMvc
        .perform(webhook(body, sign(body, "test-key", "another-secret-0123456789abcdef")))
        .andExpect(status().isUnauthorized());

    verify(roomActivity, never()).participantsChanged(anyString());
  }

  @Test
  void aBodyThatDoesNotMatchTheSignatureIsRejected() throws Exception {
    String signed = event("participant_joined");
    String tampered = event("participant_left");

    mockMvc
        .perform(webhook(tampered, sign(signed, "test-key", "test-secret-0123456789abcdef")))
        .andExpect(status().isUnauthorized());

    verify(roomActivity, never()).participantsChanged(anyString());
  }

  @Test
  void aMissingSignatureIsRejected() throws Exception {
    mockMvc
        .perform(post(LiveKitWebhookController.PATH).contentType(WEBHOOK_JSON).content(event("x")))
        .andExpect(status().isUnauthorized());
  }

  private static MockHttpServletRequestBuilder webhook(String body, String signature) {
    return post(LiveKitWebhookController.PATH)
        .contentType(WEBHOOK_JSON)
        .header("Authorization", signature)
        .content(body);
  }

  private static String trackEvent(String type, String source) {
    return "{\"event\":\""
        + type
        + "\",\"room\":{\"name\":\""
        + ROOM
        + "\"},\"track\":{\"source\":\""
        + source
        + "\"},\"id\":\"EV_1\"}";
  }

  private static String event(String type) {
    return "{\"event\":\"" + type + "\",\"room\":{\"name\":\"" + ROOM + "\"},\"id\":\"EV_1\"}";
  }

  /** Firma como LiveKit: un JWT del proyecto con el SHA-256 del cuerpo en el claim sha256. */
  private static String sign(String body, String apiKey, String secret) throws Exception {
    byte[] digest =
        MessageDigest.getInstance("SHA-256").digest(body.getBytes(StandardCharsets.UTF_8));
    AccessToken token = new AccessToken(apiKey, secret);
    token.setSha256(Base64.getEncoder().encodeToString(digest));
    return token.toJwt();
  }
}
