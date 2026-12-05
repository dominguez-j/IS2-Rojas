package com.discordia.server.application.usecase.emoji;

import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.CLOCK;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.NOW;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.pendingEmoji;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.emoji.ConfirmEmojiFileDeletionCommand;
import com.discordia.server.application.port.out.EmojiFileDeletionRepositoryPort;
import com.discordia.server.domain.model.EmojiFileDeletion;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ConfirmEmojiFileDeletionServiceTest {

  private final EmojiFileDeletionRepositoryPort deletions =
      mock(EmojiFileDeletionRepositoryPort.class);
  private final ConfirmEmojiFileDeletionService service =
      new ConfirmEmojiFileDeletionService(deletions, CLOCK);
  private final EmojiFileDeletion deletion =
      EmojiFileDeletion.requested(pendingEmoji("party"), "REJECTED", NOW.minusSeconds(60));

  @Test
  void marksTheDeletionAsCompleted() {
    when(deletions.findByIdForUpdate(deletion.deletionId())).thenReturn(Optional.of(deletion));

    service.execute(
        new ConfirmEmojiFileDeletionCommand(deletion.deletionId(), deletion.emojiId(), 1));

    ArgumentCaptor<EmojiFileDeletion> saved = ArgumentCaptor.forClass(EmojiFileDeletion.class);
    verify(deletions).save(saved.capture());
    assertThat(saved.getValue().completedAt()).isEqualTo(NOW);
  }

  @Test
  void aRepeatedConfirmationChangesNothing() {
    var completed = deletion.complete(1, NOW.minusSeconds(5));
    when(deletions.findByIdForUpdate(deletion.deletionId())).thenReturn(Optional.of(completed));

    service.execute(
        new ConfirmEmojiFileDeletionCommand(deletion.deletionId(), deletion.emojiId(), 1));

    verify(deletions, never()).save(any());
  }

  @Test
  void rejectsConfirmationsThatDoNotMatchARequestedDeletion() {
    when(deletions.findByIdForUpdate(deletion.deletionId())).thenReturn(Optional.of(deletion));

    assertThatThrownBy(
            () ->
                service.execute(
                    new ConfirmEmojiFileDeletionCommand(UUID.randomUUID(), deletion.emojiId(), 1)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                service.execute(
                    new ConfirmEmojiFileDeletionCommand(
                        deletion.deletionId(), UUID.randomUUID(), 1)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                service.execute(
                    new ConfirmEmojiFileDeletionCommand(
                        deletion.deletionId(), deletion.emojiId(), 2)))
        .isInstanceOf(IllegalArgumentException.class);
    verify(deletions, never()).save(any());
  }
}
