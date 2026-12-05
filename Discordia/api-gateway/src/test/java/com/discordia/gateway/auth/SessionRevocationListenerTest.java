package com.discordia.gateway.auth;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.gateway.auth.device.LinkedDeviceSessions;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;
import tools.jackson.databind.ObjectMapper;

class SessionRevocationListenerTest {

  @Test
  void revokesSessionsUsingUsernameFromRevocationEvent() {
    RefreshTokenService refreshTokens = mock(RefreshTokenService.class);
    LinkedDeviceSessions linked = mock(LinkedDeviceSessions.class);
    when(refreshTokens.revokeAll("mateo")).thenReturn(Mono.empty());
    when(linked.revokeAll("mateo")).thenReturn(Mono.empty());
    SessionRevocationListener listener =
        new SessionRevocationListener(refreshTokens, new ObjectMapper(), linked);

    listener.onSessionsRevoked(
        """
        {"event_id":"event-1","username":"mateo","occurred_at":"2026-10-01T12:00:00Z"}
        """);

    verify(refreshTokens).revokeAll("mateo");
    verify(linked).revokeAll("mateo");
  }
}
