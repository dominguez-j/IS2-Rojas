package com.discordia.server.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.discordia.server.domain.exception.emoji.EmojiImageFormatInvalidException;
import com.discordia.server.domain.exception.emoji.EmojiImageTooLargeException;
import com.discordia.server.domain.exception.emoji.EmojiNameInvalidException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class ServerEmojiTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final UUID EMOJI_ID = UUID.fromString("00000000-0000-0000-0000-000000000200");
  private static final Instant NOW = Instant.parse("2026-11-03T12:00:00Z");

  @Test
  void startsPendingAndAlreadyOccupiesASlot() {
    ServerEmoji emoji = pending(" party_1 ");

    assertThat(emoji.name()).isEqualTo("party_1");
    assertThat(emoji.status()).isEqualTo(EmojiStatus.PENDING);
    assertThat(emoji.createdBy()).isEqualTo("mateo");
    assertThat(emoji.occupiesSlot()).isTrue();
    assertThat(emoji.isAvailable()).isFalse();
    assertThat(emoji.hasImage()).isFalse();
  }

  @Test
  void approvalKeepsWhatTheImageServiceMeasured() {
    ServerEmoji approved = pending("party").approve("emojis/" + EMOJI_ID, "image/gif", 2048);

    assertThat(approved.isAvailable()).isTrue();
    assertThat(approved.imageObject()).isEqualTo("emojis/" + EMOJI_ID);
    assertThat(approved.contentType()).isEqualTo("image/gif");
    assertThat(approved.sizeBytes()).isEqualTo(2048);
  }

  @Test
  void rejectionAndExpirationFreeTheSlot() {
    ServerEmoji rejected = pending("party").reject(" INVALID_IMAGE_FORMAT ");
    ServerEmoji expired = pending("party").expire();

    assertThat(rejected.status()).isEqualTo(EmojiStatus.REJECTED);
    assertThat(rejected.rejectionReason()).isEqualTo("INVALID_IMAGE_FORMAT");
    assertThat(rejected.occupiesSlot()).isFalse();
    assertThat(expired.status()).isEqualTo(EmojiStatus.EXPIRED);
    assertThat(expired.occupiesSlot()).isFalse();
    assertThat(pending("party").reject(null).rejectionReason()).isEqualTo("REJECTED");
  }

  @Test
  void deletingKeepsTheImageSoHistoryStillResolvesIt() {
    ServerEmoji available = pending("party").approve("emojis/" + EMOJI_ID, "image/png", 10);

    ServerEmoji deleted = available.delete("Lucia", NOW.plusSeconds(60));

    assertThat(deleted.isAvailable()).isFalse();
    assertThat(deleted.occupiesSlot()).isFalse();
    assertThat(deleted.hasImage()).isTrue();
    assertThat(deleted.deletedBy()).isEqualTo("lucia");
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(
      strings = {
        "",
        "a",
        "con espacio",
        "tilde_á",
        "dos:puntos",
        "123456789012345678901234567890123"
      })
  void rejectsInvalidNames(String name) {
    assertThatThrownBy(() -> ServerEmoji.validName(name))
        .isInstanceOf(EmojiNameInvalidException.class);
  }

  @Test
  void acceptsOnlyTheDeclaredFormatsAndSizesOfAnEmoji() {
    assertThat(new EmojiUpload("image/gif", EmojiUpload.MAX_SIZE_BYTES).sizeBytes())
        .isEqualTo(EmojiUpload.MAX_SIZE_BYTES);
    assertThatThrownBy(() -> new EmojiUpload("image/jpeg", 10))
        .isInstanceOf(EmojiImageFormatInvalidException.class);
    assertThatThrownBy(() -> new EmojiUpload(null, 10))
        .isInstanceOf(EmojiImageFormatInvalidException.class);
    assertThatThrownBy(() -> new EmojiUpload("image/png", 0))
        .isInstanceOf(EmojiImageFormatInvalidException.class);
    assertThatThrownBy(() -> new EmojiUpload("image/png", EmojiUpload.MAX_SIZE_BYTES + 1))
        .isInstanceOf(EmojiImageTooLargeException.class);
  }

  private static ServerEmoji pending(String name) {
    return ServerEmoji.pending(
        EMOJI_ID,
        SERVER_ID,
        name,
        new EmojiUpload("image/png", 10),
        "Mateo",
        NOW,
        NOW.plusSeconds(600));
  }
}
