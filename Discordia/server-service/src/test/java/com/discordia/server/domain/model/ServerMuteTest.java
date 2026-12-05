package com.discordia.server.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.discordia.server.domain.exception.InvalidUsernameException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ServerMuteTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");

  @Test
  void shouldNormalizeUsernames() {
    ServerMute mute = ServerMute.of(SERVER_ID, "  Lucia ", " Mateo ", NOW, NOW.plusSeconds(60));

    assertThat(mute.serverId()).isEqualTo(SERVER_ID);
    assertThat(mute.username()).isEqualTo("lucia");
    assertThat(mute.mutedBy()).isEqualTo("mateo");
    assertThat(mute.mutedAt()).isEqualTo(NOW);
    assertThat(mute.mutedUntil()).isEqualTo(NOW.plusSeconds(60));
  }

  @Test
  void shouldRejectAnInvalidUsername() {
    assertThatThrownBy(() -> ServerMute.of(SERVER_ID, "ab", "mateo", NOW, NOW.plusSeconds(60)))
        .isInstanceOf(InvalidUsernameException.class);
  }

  @Test
  void shouldRequireTimestamps() {
    assertThatThrownBy(() -> ServerMute.of(SERVER_ID, "lucia", "mateo", null, NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Mute timestamps are required");
  }

  @Test
  void shouldRejectAWindowThatDoesNotEndAfterItStarts() {
    assertThatThrownBy(() -> ServerMute.of(SERVER_ID, "lucia", "mateo", NOW, NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Mute must end after it starts");
  }

  @Test
  void shouldBeActiveOnlyBeforeTheEnd() {
    ServerMute mute = ServerMute.of(SERVER_ID, "lucia", "mateo", NOW, NOW.plusSeconds(60));

    assertThat(mute.isActiveAt(NOW)).isTrue();
    assertThat(mute.isActiveAt(NOW.plusSeconds(59))).isTrue();
    assertThat(mute.isActiveAt(NOW.plusSeconds(60))).isFalse();
  }
}
