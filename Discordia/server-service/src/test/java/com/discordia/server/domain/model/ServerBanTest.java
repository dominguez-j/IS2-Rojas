package com.discordia.server.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.discordia.server.domain.exception.InvalidUsernameException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ServerBanTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");

  @Test
  void shouldNormalizeUsernames() {
    ServerBan ban = ServerBan.of(SERVER_ID, "  Lucia ", " Mateo ", NOW);

    assertThat(ban.serverId()).isEqualTo(SERVER_ID);
    assertThat(ban.username()).isEqualTo("lucia");
    assertThat(ban.bannedBy()).isEqualTo("mateo");
    assertThat(ban.bannedAt()).isEqualTo(NOW);
  }

  @Test
  void shouldRejectAnInvalidUsername() {
    assertThatThrownBy(() -> ServerBan.of(SERVER_ID, "ab", "mateo", NOW))
        .isInstanceOf(InvalidUsernameException.class);
  }

  @Test
  void shouldRequireATimestamp() {
    assertThatThrownBy(() -> ServerBan.of(SERVER_ID, "lucia", "mateo", null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Ban timestamp is required");
  }
}
