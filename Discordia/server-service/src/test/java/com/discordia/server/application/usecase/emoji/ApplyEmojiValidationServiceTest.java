package com.discordia.server.application.usecase.emoji;

import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.emoji;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.pendingEmoji;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.emoji.ApplyEmojiValidationCommand;
import com.discordia.server.application.port.out.ServerEmojiRepositoryPort;
import com.discordia.server.domain.model.EmojiStatus;
import com.discordia.server.domain.model.ServerEmoji;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ApplyEmojiValidationServiceTest {

  private ServerEmojiRepositoryPort emojis;
  private EmojiFileCleanup fileCleanup;
  private ApplyEmojiValidationService service;

  @BeforeEach
  void setUp() {
    emojis = mock(ServerEmojiRepositoryPort.class);
    when(emojis.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    fileCleanup = mock(EmojiFileCleanup.class);
    service = new ApplyEmojiValidationService(emojis, fileCleanup);
  }

  @Test
  void anApprovalMakesThePendingEmojiAvailableWithTheValidatedImage() {
    ServerEmoji pending = pendingEmoji("party");
    when(emojis.findByIdForUpdate(pending.emojiId())).thenReturn(Optional.of(pending));

    service.execute(
        new ApplyEmojiValidationCommand(
            pending.emojiId(), true, "emojis/" + pending.emojiId(), "image/gif", 4096, null));

    ArgumentCaptor<ServerEmoji> saved = ArgumentCaptor.forClass(ServerEmoji.class);
    verify(emojis).save(saved.capture());
    assertThat(saved.getValue().isAvailable()).isTrue();
    assertThat(saved.getValue().imageObject()).isEqualTo("emojis/" + pending.emojiId());
    assertThat(saved.getValue().contentType()).isEqualTo("image/gif");
    verify(fileCleanup, never()).request(any(), any());
  }

  @Test
  void aRejectionKeepsTheReasonAndFreesTheSlot() {
    ServerEmoji pending = pendingEmoji("party");
    when(emojis.findByIdForUpdate(pending.emojiId())).thenReturn(Optional.of(pending));

    service.execute(
        new ApplyEmojiValidationCommand(
            pending.emojiId(), false, null, null, 0, "INVALID_IMAGE_FORMAT"));

    ArgumentCaptor<ServerEmoji> saved = ArgumentCaptor.forClass(ServerEmoji.class);
    verify(emojis).save(saved.capture());
    assertThat(saved.getValue().status()).isEqualTo(EmojiStatus.REJECTED);
    assertThat(saved.getValue().rejectionReason()).isEqualTo("INVALID_IMAGE_FORMAT");
    verify(fileCleanup).request(saved.getValue(), EmojiFileCleanup.REJECTED);
  }

  @Test
  void ignoresDuplicatesLateResultsAndUnknownEmojis() {
    ServerEmoji available = emoji("party");
    ServerEmoji expired = pendingEmoji("old").expire();
    when(emojis.findByIdForUpdate(available.emojiId())).thenReturn(Optional.of(available));
    when(emojis.findByIdForUpdate(expired.emojiId())).thenReturn(Optional.of(expired));

    service.execute(
        new ApplyEmojiValidationCommand(available.emojiId(), false, null, null, 0, "X"));
    service.execute(
        new ApplyEmojiValidationCommand(expired.emojiId(), true, "emojis/x", "image/png", 1, null));
    service.execute(
        new ApplyEmojiValidationCommand(UUID.randomUUID(), true, "emojis/y", "image/png", 1, null));

    verify(emojis, never()).save(any());
    verify(fileCleanup, never()).request(any(), any());
  }
}
