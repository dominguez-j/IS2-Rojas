package com.discordia.server.application.usecase.emoji;

import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.CLOCK;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.EMOJI_ID;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.MEMBER;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.MODERATOR;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.NOW;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.SERVER_ID;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.emoji;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.server;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.emoji.DeleteServerEmojiCommand;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerEmojiRepositoryPort;
import com.discordia.server.domain.exception.emoji.EmojiNotFoundException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.ServerEmoji;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class DeleteServerEmojiServiceTest {

  private EmojiTestFixtures fixtures;
  private ServerEmojiRepositoryPort emojis;
  private ModerationAuditLoggerPort audit;
  private DeleteServerEmojiService service;

  @BeforeEach
  void setUp() {
    fixtures = new EmojiTestFixtures();
    emojis = mock(ServerEmojiRepositoryPort.class);
    audit = mock(ModerationAuditLoggerPort.class);
    service = new DeleteServerEmojiService(emojis, fixtures.verifier, CLOCK, audit);
    when(fixtures.servers.findById(SERVER_ID)).thenReturn(Optional.of(server()));
  }

  @Test
  void shouldSoftDeleteTheEmojiKeepingItsImage() {
    ServerEmoji existing = emoji("party");
    when(emojis.findAvailableByIdAndServerId(EMOJI_ID, SERVER_ID))
        .thenReturn(Optional.of(existing));
    when(emojis.save(any(ServerEmoji.class))).thenAnswer(invocation -> invocation.getArgument(0));

    service.execute(new DeleteServerEmojiCommand(SERVER_ID, EMOJI_ID, MODERATOR));

    ArgumentCaptor<ServerEmoji> saved = ArgumentCaptor.forClass(ServerEmoji.class);
    verify(emojis).save(saved.capture());
    assertThat(saved.getValue().isAvailable()).isFalse();
    assertThat(saved.getValue().deletedBy()).isEqualTo(MODERATOR);
    assertThat(saved.getValue().deletedAt()).isEqualTo(NOW);
    assertThat(saved.getValue().imageObject()).isEqualTo(existing.imageObject());

    ArgumentCaptor<ModerationAuditEntry> auditCaptor =
        ArgumentCaptor.forClass(ModerationAuditEntry.class);
    verify(audit).log(auditCaptor.capture());
    ModerationAuditEntry entry = auditCaptor.getValue();
    assertThat(entry.serverId()).isEqualTo(SERVER_ID);
    assertThat(entry.actor()).isEqualTo(MODERATOR);
    assertThat(entry.action()).isEqualTo(ModerationAction.EMOJI_DELETED);
    assertThat(entry.target()).isEqualTo("party");
    assertThat(entry.createdAt()).isEqualTo(NOW);
  }

  @Test
  void shouldRejectAMemberWithoutManageEmojis() {
    assertThatThrownBy(
            () -> service.execute(new DeleteServerEmojiCommand(SERVER_ID, EMOJI_ID, MEMBER)))
        .isInstanceOf(ServerAccessDeniedException.class);

    verify(emojis, never()).save(any());
  }

  @Test
  void shouldFailWhenTheEmojiDoesNotExistOrWasAlreadyDeleted() {
    when(emojis.findAvailableByIdAndServerId(EMOJI_ID, SERVER_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () -> service.execute(new DeleteServerEmojiCommand(SERVER_ID, EMOJI_ID, MODERATOR)))
        .isInstanceOf(EmojiNotFoundException.class);
  }
}
