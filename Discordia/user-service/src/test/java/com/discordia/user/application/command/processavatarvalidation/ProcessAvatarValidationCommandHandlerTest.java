package com.discordia.user.application.command.processavatarvalidation;

import static com.discordia.user.AvatarTestFixtures.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.user.application.port.out.*;
import com.discordia.user.application.service.avatar.AvatarThumbnailInvalidator;
import com.discordia.user.application.service.avatar.AvatarThumbnailRefresh;
import com.discordia.user.domain.exception.InvalidAvatarValidationException;
import com.discordia.user.domain.model.*;
import com.discordia.user.domain.model.valueObject.AvatarUploadStatus;
import com.discordia.user.domain.port.out.AvatarSettingsRepositoryPort;
import com.discordia.user.domain.port.out.AvatarUploadRepositoryPort;
import com.discordia.user.domain.port.out.AvatarValidationInboxPort;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ProcessAvatarValidationCommandHandlerTest {
  private final AvatarUploadRepositoryPort uploads = mock(AvatarUploadRepositoryPort.class);
  private final AvatarValidationInboxPort inbox = mock(AvatarValidationInboxPort.class);
  private final AvatarCleanupPort cleanup = mock(AvatarCleanupPort.class);
  private final AvatarThumbnailRefresh thumbnailRefresh = mock(AvatarThumbnailRefresh.class);
  private final ProcessAvatarValidationCommandHandler handler =
      new ProcessAvatarValidationCommandHandlerImpl(
          uploads,
          inbox,
          mock(AvatarSettingsRepositoryPort.class),
          cleanup,
          Clock.fixed(NOW, ZoneOffset.UTC),
          new com.discordia.user.domain.modelService.avatar.AvatarSelectionServiceImpl(),
          mock(AvatarThumbnailInvalidator.class),
          thumbnailRefresh);

  @Test
  void replacesOlderCurrentAndRecordsReceiptAfterChanges() {
    var previous = upload(1);
    var current = previous.applyImageValidationResult(approved(previous), true);
    var candidate = upload(2);
    when(uploads.lockOwner(candidate.owner())).thenReturn(true);
    when(uploads.findOwner(candidate.uploadId())).thenReturn(Optional.of(candidate.owner()));
    when(uploads.findById(candidate.uploadId())).thenReturn(Optional.of(candidate));
    when(uploads.findCurrent(candidate.owner())).thenReturn(Optional.of(current));
    UUID eventId = UUID.randomUUID();
    handler.handle(
        new ProcessAvatarValidationCommand(eventId, candidate.uploadId(), approved(candidate)));
    var saved = ArgumentCaptor.forClass(AvatarUpload.class);
    verify(uploads, times(2)).save(saved.capture());
    assertThat(saved.getAllValues())
        .extracting(AvatarUpload::status)
        .containsExactly(AvatarUploadStatus.EXPIRED, AvatarUploadStatus.VALID);
    verify(cleanup).recordAvatarDeletionAndEnqueueRequest(saved.getAllValues().getFirst());
    verify(inbox).recordProcessed(eventId, candidate.uploadId(), NOW);
  }

  @Test
  void inactiveOwnerApprovalIsRecordedWithoutCreatingADeletionObligation() {
    var candidate = upload(1);
    when(uploads.findOwner(candidate.uploadId())).thenReturn(Optional.of(candidate.owner()));
    when(uploads.findById(candidate.uploadId())).thenReturn(Optional.of(candidate));
    UUID eventId = UUID.randomUUID();
    handler.handle(
        new ProcessAvatarValidationCommand(eventId, candidate.uploadId(), approved(candidate)));
    var saved = ArgumentCaptor.forClass(AvatarUpload.class);
    verify(uploads).save(saved.capture());
    assertThat(saved.getValue().status()).isEqualTo(AvatarUploadStatus.VALID);
    assertThat(saved.getValue().statusReason()).isNull();
    verifyNoInteractions(cleanup);
    verify(inbox).recordProcessed(eventId, candidate.uploadId(), NOW);
  }

  @Test
  void rejectsUnknownUploadWithoutRecordingReceipt() {
    var attempt = upload(1);
    assertThatThrownBy(
            () ->
                handler.handle(
                    new ProcessAvatarValidationCommand(
                        UUID.randomUUID(), attempt.uploadId(), approved(attempt))))
        .isInstanceOf(InvalidAvatarValidationException.class);
    verifyNoInteractions(inbox, cleanup);
  }
}
