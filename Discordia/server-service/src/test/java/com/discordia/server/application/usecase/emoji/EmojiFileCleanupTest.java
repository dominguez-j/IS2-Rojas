package com.discordia.server.application.usecase.emoji;

import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.CLOCK;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.NOW;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.pendingEmoji;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.port.out.EmojiFileDeletionRepositoryPort;
import com.discordia.server.application.port.out.EmojiFileDeletionRequestPort;
import com.discordia.server.domain.model.EmojiFileDeletion;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class EmojiFileCleanupTest {

  private final EmojiFileDeletionRepositoryPort deletions =
      mock(EmojiFileDeletionRepositoryPort.class);
  private final EmojiFileDeletionRequestPort requests = mock(EmojiFileDeletionRequestPort.class);
  private final EmojiFileCleanup cleanup = new EmojiFileCleanup(deletions, requests, CLOCK);

  @Test
  void recordsTheDeletionAndRequestsTheSavedOne() {
    var emoji = pendingEmoji("party").reject("INVALID_IMAGE_FORMAT");
    when(deletions.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

    cleanup.request(emoji, EmojiFileCleanup.REJECTED);

    ArgumentCaptor<EmojiFileDeletion> saved = ArgumentCaptor.forClass(EmojiFileDeletion.class);
    verify(deletions).save(saved.capture());
    assertThat(saved.getValue().emojiId()).isEqualTo(emoji.emojiId());
    assertThat(saved.getValue().reason()).isEqualTo("REJECTED");
    assertThat(saved.getValue().requestedAt()).isEqualTo(NOW);
    verify(requests).request(saved.getValue());
  }

  @Test
  void anEmojiWithAPreviousDeletionIsNotRequestedAgain() {
    var emoji = pendingEmoji("party").reject("INVALID_IMAGE_FORMAT");
    when(deletions.existsByEmojiId(emoji.emojiId())).thenReturn(true);

    cleanup.request(emoji, EmojiFileCleanup.SERVER_DELETED);

    verify(deletions, never()).save(any());
    verify(requests, never()).request(any());
  }
}
