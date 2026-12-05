package com.discordia.gateway.auth;

import com.discordia.gateway.auth.device.LinkedDeviceSessions;
import java.time.Duration;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class SessionRevocationListener {
  private final RefreshTokenService refreshTokens;
  private final ObjectMapper objectMapper;
  private final LinkedDeviceSessions linkedDeviceSessions;

  public SessionRevocationListener(
      RefreshTokenService refreshTokens,
      ObjectMapper objectMapper,
      LinkedDeviceSessions linkedDeviceSessions) {
    this.refreshTokens = refreshTokens;
    this.objectMapper = objectMapper;
    this.linkedDeviceSessions = linkedDeviceSessions;
  }

  @RabbitListener(queues = "${sessions.revoke-queue:gateway.auth.sessions.revoke.v2}")
  public void onSessionsRevoked(String payload) {
    SessionRevocationEvent event = objectMapper.readValue(payload, SessionRevocationEvent.class);
    linkedDeviceSessions
        .revokeAll(event.username())
        .then(reactor.core.publisher.Mono.defer(() -> refreshTokens.revokeAll(event.username())))
        .block(Duration.ofSeconds(5));
  }

  private record SessionRevocationEvent(String event_id, String username, String occurred_at) {}
}
