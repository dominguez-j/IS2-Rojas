package com.discordia.server.application.usecase.emoji;

import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.CLOCK;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.MEMBER;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.MODERATOR;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.NOW;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.OWNER;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.SERVER_ID;
import static com.discordia.server.application.usecase.emoji.EmojiTestFixtures.server;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.emoji.RequestEmojiUploadCommand;
import com.discordia.server.application.port.out.EmojiImageStoragePort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerEmojiRepositoryPort;
import com.discordia.server.application.result.emoji.SignedEmojiUpload;
import com.discordia.server.domain.exception.emoji.EmojiCapacityExceededException;
import com.discordia.server.domain.exception.emoji.EmojiImageFormatInvalidException;
import com.discordia.server.domain.exception.emoji.EmojiImageTooLargeException;
import com.discordia.server.domain.exception.emoji.EmojiNameAlreadyExistsException;
import com.discordia.server.domain.exception.emoji.EmojiNameInvalidException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.EmojiStatus;
import com.discordia.server.domain.model.EmojiUpload;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.ServerEmoji;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class RequestEmojiUploadServiceTest {

  private EmojiTestFixtures fixtures;
  private ServerEmojiRepositoryPort emojis;
  private EmojiImageStoragePort storage;
  private ModerationAuditLoggerPort audit;
  private RequestEmojiUploadService service;

  @BeforeEach
  void setUp() {
    fixtures = new EmojiTestFixtures();
    emojis = mock(ServerEmojiRepositoryPort.class);
    storage = mock(EmojiImageStoragePort.class);
    audit = mock(ModerationAuditLoggerPort.class);
    service =
        new RequestEmojiUploadService(
            fixtures.servers,
            emojis,
            storage,
            fixtures.verifier,
            new ServerEmojiCapacity(),
            CLOCK,
            audit);

    when(fixtures.servers.findByIdForUpdate(SERVER_ID)).thenReturn(Optional.of(server()));
    when(storage.uploadUrl(any(UUID.class), any(EmojiUpload.class)))
        .thenAnswer(
            invocation ->
                new SignedEmojiUpload(
                    "https://signed/" + invocation.getArgument(0),
                    Map.of("Content-Type", "image/gif"),
                    NOW.plusSeconds(600)));
    when(emojis.save(any(ServerEmoji.class))).thenAnswer(invocation -> invocation.getArgument(0));
  }

  @Test
  void reservesAPendingEmojiAndSignsTheUploadOfItsFile() {
    var ticket = service.execute(command("party", "image/gif", 2048, OWNER));

    ArgumentCaptor<UUID> signedId = ArgumentCaptor.forClass(UUID.class);
    verify(storage).uploadUrl(signedId.capture(), any(EmojiUpload.class));
    assertThat(ticket.emoji().emojiId()).isEqualTo(signedId.getValue());
    assertThat(ticket.emoji().status()).isEqualTo(EmojiStatus.PENDING);
    assertThat(ticket.emoji().contentType()).isEqualTo("image/gif");
    assertThat(ticket.emoji().uploadExpiresAt()).isEqualTo(NOW.plusSeconds(600));
    assertThat(ticket.upload().url()).isEqualTo("https://signed/" + signedId.getValue());

    ArgumentCaptor<ModerationAuditEntry> auditCaptor =
        ArgumentCaptor.forClass(ModerationAuditEntry.class);
    verify(audit).log(auditCaptor.capture());
    ModerationAuditEntry entry = auditCaptor.getValue();
    assertThat(entry.serverId()).isEqualTo(SERVER_ID);
    assertThat(entry.actor()).isEqualTo(OWNER);
    assertThat(entry.action()).isEqualTo(ModerationAction.EMOJI_UPLOADED);
    assertThat(entry.target()).isEqualTo("party");
    assertThat(entry.createdAt()).isEqualTo(NOW);
  }

  @Test
  void letsAMemberWhoseRoleCarriesManageEmojisRequestAnUpload() {
    assertThat(service.execute(command("party", "image/png", 10, MODERATOR)).emoji().createdBy())
        .isEqualTo(MODERATOR);
  }

  @Test
  void rejectsAMemberWithoutManageEmojis() {
    assertThatThrownBy(() -> service.execute(command("party", "image/png", 10, MEMBER)))
        .isInstanceOf(ServerAccessDeniedException.class);

    verifyNoInteractions(storage);
    verify(emojis, never()).save(any());
  }

  @Test
  void rejectsARepeatedNameWithoutSigningAnything() {
    when(emojis.existsSlotByServerIdAndNameIgnoreCase(SERVER_ID, "party")).thenReturn(true);

    assertThatThrownBy(() -> service.execute(command("party", "image/png", 10, OWNER)))
        .isInstanceOf(EmojiNameAlreadyExistsException.class);

    verifyNoInteractions(storage);
  }

  @Test
  void rejectsWhenPendingAndAvailableEmojisFillTheServer() {
    when(emojis.countSlotsInUseByServerId(SERVER_ID))
        .thenReturn((long) ServerEmojiCapacity.BASE_SLOTS);

    assertThatThrownBy(() -> service.execute(command("party", "image/png", 10, OWNER)))
        .isInstanceOf(EmojiCapacityExceededException.class);

    verifyNoInteractions(storage);
    verify(emojis, never()).save(any());
  }

  @Test
  void acceptsTheLastFreeSlot() {
    when(emojis.countSlotsInUseByServerId(SERVER_ID))
        .thenReturn((long) ServerEmojiCapacity.BASE_SLOTS - 1);

    assertThat(service.execute(command("party", "image/png", 10, OWNER)).emoji().isPending())
        .isTrue();
  }

  @Test
  void rejectsUnsupportedTypesOversizedFilesAndInvalidNamesBeforeSigning() {
    assertThatThrownBy(() -> service.execute(command("party", "image/jpeg", 10, OWNER)))
        .isInstanceOf(EmojiImageFormatInvalidException.class);
    assertThatThrownBy(
            () ->
                service.execute(
                    command("party", "image/gif", EmojiUpload.MAX_SIZE_BYTES + 1, OWNER)))
        .isInstanceOf(EmojiImageTooLargeException.class);
    assertThatThrownBy(() -> service.execute(command("con espacio", "image/png", 10, OWNER)))
        .isInstanceOf(EmojiNameInvalidException.class);

    verifyNoInteractions(storage);
  }

  @Test
  void failsWhenTheServerDoesNotExist() {
    when(fixtures.servers.findByIdForUpdate(SERVER_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.execute(command("party", "image/png", 10, OWNER)))
        .isInstanceOf(ServerNotFoundException.class);
  }

  private static RequestEmojiUploadCommand command(
      String name, String contentType, long size, String requester) {
    return new RequestEmojiUploadCommand(SERVER_ID, name, contentType, size, requester);
  }
}
