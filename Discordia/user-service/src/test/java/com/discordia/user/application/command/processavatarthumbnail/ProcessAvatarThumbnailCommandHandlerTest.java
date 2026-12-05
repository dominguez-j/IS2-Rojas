package com.discordia.user.application.command.processavatarthumbnail;

import static com.discordia.user.AvatarTestFixtures.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.user.application.service.avatar.AvatarThumbnailRefresh;
import com.discordia.user.domain.exception.InvalidAvatarThumbnailException;
import com.discordia.user.domain.model.AvatarThumbnail;
import com.discordia.user.domain.model.AvatarUpload;
import com.discordia.user.domain.model.valueObject.AvatarThumbnailResult;
import com.discordia.user.domain.model.valueObject.AvatarThumbnailStatus;
import com.discordia.user.domain.port.out.AvatarThumbnailInboxPort;
import com.discordia.user.domain.port.out.AvatarThumbnailRepositoryPort;
import com.discordia.user.domain.port.out.AvatarUploadRepositoryPort;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ProcessAvatarThumbnailCommandHandlerTest {
  private final AvatarUploadRepositoryPort uploads = mock(AvatarUploadRepositoryPort.class);
  private final AvatarThumbnailRepositoryPort thumbnails =
      mock(AvatarThumbnailRepositoryPort.class);
  private final AvatarThumbnailInboxPort inbox = mock(AvatarThumbnailInboxPort.class);
  private final AvatarThumbnailRefresh refresh = mock(AvatarThumbnailRefresh.class);
  private final ProcessAvatarThumbnailCommandHandlerImpl handler =
      new ProcessAvatarThumbnailCommandHandlerImpl(
          uploads, thumbnails, inbox, Clock.fixed(NOW, ZoneOffset.UTC), refresh);

  @Test
  void storesAvailableThumbnailAndReceiptForValidOrPendingOriginal() {
    var upload = validUpload();
    givenUpload(upload);
    var result = availableResult(upload);

    handler.handle(
        new ProcessAvatarThumbnailCommand(UUID.randomUUID(), upload.uploadId(), result, NOW));

    var saved = ArgumentCaptor.forClass(AvatarThumbnail.class);
    verify(thumbnails).save(saved.capture());
    assertThat(saved.getValue().status()).isEqualTo(AvatarThumbnailStatus.AVAILABLE);
    assertThat(saved.getValue().output()).isEqualTo(result.output());
    assertThat(saved.getValue().invalidatedAt()).isNull();
    verify(inbox).recordProcessed(any(), eq(upload.uploadId()), eq(NOW));
    verify(refresh).whenAvailable(upload, saved.getValue());
  }

  @Test
  void storesTerminalFailureWithoutOutput() {
    var upload = upload(1);
    givenUpload(upload);

    handler.handle(
        new ProcessAvatarThumbnailCommand(
            UUID.randomUUID(),
            upload.uploadId(),
            AvatarThumbnailResult.failed(upload.uploadId(), "OUTPUT_TOO_LARGE"),
            NOW));

    var saved = ArgumentCaptor.forClass(AvatarThumbnail.class);
    verify(thumbnails).save(saved.capture());
    assertThat(saved.getValue().status()).isEqualTo(AvatarThumbnailStatus.FAILED);
    assertThat(saved.getValue().failureReason()).isEqualTo("OUTPUT_TOO_LARGE");
    assertThat(saved.getValue().output()).isNull();
  }

  @Test
  void discardsDuplicateEventWithoutWritingOrLoggingSensitiveData() {
    var upload = upload(1);
    UUID eventId = UUID.randomUUID();
    when(uploads.findOwner(upload.uploadId())).thenReturn(Optional.of(upload.owner()));
    when(inbox.findProcessedUpload(eventId)).thenReturn(Optional.of(upload.uploadId()));

    handler.handle(
        new ProcessAvatarThumbnailCommand(
            eventId, upload.uploadId(), availableResult(upload), NOW));

    verify(thumbnails, never()).save(any());
    verify(inbox, never()).recordProcessed(any(), any(), any());
    verifyNoInteractions(refresh);
  }

  @Test
  void rejectsReusedEventIdAndUnknownUploads() {
    var upload = upload(1);
    UUID eventId = UUID.randomUUID();
    when(uploads.findOwner(upload.uploadId())).thenReturn(Optional.of(upload.owner()));
    when(inbox.findProcessedUpload(eventId)).thenReturn(Optional.of(UUID.randomUUID()));

    assertThatThrownBy(
            () ->
                handler.handle(
                    new ProcessAvatarThumbnailCommand(
                        eventId, upload.uploadId(), availableResult(upload), NOW)))
        .isInstanceOf(InvalidAvatarThumbnailException.class);
    verify(thumbnails, never()).save(any());

    var unknown = upload(2);
    assertThatThrownBy(
            () ->
                handler.handle(
                    new ProcessAvatarThumbnailCommand(
                        UUID.randomUUID(), unknown.uploadId(), availableResult(unknown), NOW)))
        .isInstanceOf(InvalidAvatarThumbnailException.class)
        .hasMessage("Unknown avatar upload");
  }

  @Test
  void rejectsConflictingTerminalResultAlreadyRegistered() {
    var upload = upload(1);
    givenUpload(upload);
    when(thumbnails.findById(upload.uploadId())).thenReturn(Optional.of(failedThumbnail(upload)));

    assertThatThrownBy(
            () ->
                handler.handle(
                    new ProcessAvatarThumbnailCommand(
                        UUID.randomUUID(), upload.uploadId(), availableResult(upload), NOW)))
        .isInstanceOf(InvalidAvatarThumbnailException.class)
        .hasMessage("Conflicting avatar thumbnail result");
    verify(thumbnails, never()).save(any());
    verify(inbox, never()).recordProcessed(any(), any(), any());
  }

  @Test
  void lateThumbnailForDiscardedOriginalIsPersistedInvalidatedForAudit() {
    var upload = upload(1).cancel("REMOVED", NOW);
    givenUpload(upload);

    handler.handle(
        new ProcessAvatarThumbnailCommand(
            UUID.randomUUID(), upload.uploadId(), availableResult(upload), NOW));

    var saved = ArgumentCaptor.forClass(AvatarThumbnail.class);
    verify(thumbnails).save(saved.capture());
    assertThat(saved.getValue().status()).isEqualTo(AvatarThumbnailStatus.INVALIDATED);
    assertThat(saved.getValue().invalidatedAt()).isEqualTo(NOW);
    assertThat(saved.getValue().isServable()).isFalse();
  }

  private void givenUpload(AvatarUpload upload) {
    when(uploads.findOwner(upload.uploadId())).thenReturn(Optional.of(upload.owner()));
    when(uploads.findById(upload.uploadId())).thenReturn(Optional.of(upload));
  }

  private static AvatarUpload validUpload() {
    var upload = upload(1);
    return upload.applyImageValidationResult(approved(upload), true);
  }

  private static AvatarThumbnailResult availableResult(AvatarUpload upload) {
    var thumbnail = availableThumbnail(upload);
    return AvatarThumbnailResult.available(
        upload.uploadId(),
        thumbnail.output(),
        thumbnail.contentType(),
        thumbnail.sizeBytes(),
        thumbnail.width(),
        thumbnail.height());
  }
}
