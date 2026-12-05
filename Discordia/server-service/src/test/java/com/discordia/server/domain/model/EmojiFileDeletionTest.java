package com.discordia.server.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EmojiFileDeletionTest {

  private static final Instant NOW = Instant.parse("2026-11-12T12:00:00Z");

  private static ServerEmoji pending() {
    return ServerEmoji.pending(
        UUID.randomUUID(),
        UUID.randomUUID(),
        "party",
        new EmojiUpload("image/png", 10),
        "mateo",
        NOW,
        Instant.parse("2026-11-12T12:10:00.123456789Z"));
  }

  @Test
  void startsAfterTheUploadUrlExpiresWithMicrosecondPrecision() {
    var emoji = pending();

    var deletion = EmojiFileDeletion.requested(emoji, "REJECTED", NOW);

    assertThat(deletion.emojiId()).isEqualTo(emoji.emojiId());
    assertThat(deletion.serverId()).isEqualTo(emoji.serverId());
    assertThat(deletion.notBefore()).isEqualTo(Instant.parse("2026-11-12T12:11:00.123456Z"));
    assertThat(deletion.requestNo()).isEqualTo(1);
    assertThat(deletion.requestedAt()).isEqualTo(NOW);
    assertThat(deletion.isCompleted()).isFalse();
  }

  @Test
  void aRetryKeepsTheSameDeletionWithTheNextNumber() {
    var first = EmojiFileDeletion.requested(pending(), "EXPIRED", NOW);
    var later = NOW.plusSeconds(900);

    var retry = first.retry(later);

    assertThat(retry.deletionId()).isEqualTo(first.deletionId());
    assertThat(retry.notBefore()).isEqualTo(first.notBefore());
    assertThat(retry.reason()).isEqualTo("EXPIRED");
    assertThat(retry.requestNo()).isEqualTo(2);
    assertThat(retry.requestedAt()).isEqualTo(later);
  }

  @Test
  void completesOnceAndOnlyForANumberThatWasRequested() {
    var deletion = EmojiFileDeletion.requested(pending(), "SERVER_DELETED", NOW).retry(NOW);
    var done = NOW.plusSeconds(5);

    var completed = deletion.complete(1, done);

    assertThat(completed.completedAt()).isEqualTo(done);
    assertThat(completed.complete(2, done.plusSeconds(5))).isEqualTo(completed);
    assertThatThrownBy(() -> deletion.complete(3, done))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> deletion.complete(0, done))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
