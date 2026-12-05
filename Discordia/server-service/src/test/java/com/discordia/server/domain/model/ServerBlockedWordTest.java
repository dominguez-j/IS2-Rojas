package com.discordia.server.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class ServerBlockedWordTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

  @Test
  void shouldNormalizeToLowercaseAndTrim() {
    ServerBlockedWord word = ServerBlockedWord.of(SERVER_ID, "  Insulto ");

    assertThat(word.word()).isEqualTo("insulto");
  }

  @Test
  void shouldRejectAnEmptyWord() {
    assertThatThrownBy(() -> ServerBlockedWord.of(SERVER_ID, "   "))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Blocked word must not be empty");
  }

  @Test
  void shouldBeEqualAcrossCaseDifferences() {
    ServerBlockedWord upper = ServerBlockedWord.of(SERVER_ID, "Tonto");
    ServerBlockedWord lower = ServerBlockedWord.of(SERVER_ID, "tonto");

    assertThat(upper).isEqualTo(lower);
    assertThat(upper.hashCode()).isEqualTo(lower.hashCode());
  }
}
