package com.discordia.server.application.usecase.icon;

import static com.discordia.server.application.usecase.icon.IconTestFixtures.CLOCK;
import static com.discordia.server.application.usecase.icon.IconTestFixtures.CROP;
import static com.discordia.server.application.usecase.icon.IconTestFixtures.MEMBER;
import static com.discordia.server.application.usecase.icon.IconTestFixtures.NOW;
import static com.discordia.server.application.usecase.icon.IconTestFixtures.OWNER;
import static com.discordia.server.application.usecase.icon.IconTestFixtures.SERVER_ID;
import static com.discordia.server.application.usecase.icon.IconTestFixtures.current;
import static com.discordia.server.application.usecase.icon.IconTestFixtures.pending;
import static com.discordia.server.application.usecase.icon.IconTestFixtures.server;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.icon.ApplyServerIconThumbnailCommand;
import com.discordia.server.application.command.icon.ApplyServerIconValidationCommand;
import com.discordia.server.application.command.icon.RequestServerIconUploadCommand;
import com.discordia.server.application.command.icon.UpdateServerIconCropCommand;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerIconImageStoragePort;
import com.discordia.server.application.port.out.ServerIconUploadRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.icon.SignedServerIconRead;
import com.discordia.server.application.result.icon.SignedServerIconUpload;
import com.discordia.server.domain.exception.icon.ServerIconImageFormatInvalidException;
import com.discordia.server.domain.exception.icon.ServerIconNotFoundException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.IconCrop;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.ServerIconFileDeletion;
import com.discordia.server.domain.model.ServerIconStatus;
import com.discordia.server.domain.model.ServerIconThumbnailState;
import com.discordia.server.domain.model.ServerIconUpload;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ServerIconWriteServicesTest {

  private ServerRepositoryPort servers;
  private ServerIconUploadRepositoryPort uploads;
  private ServerIconImageStoragePort storage;
  private ServerIconFileCleanup fileCleanup;
  private ModerationAuditLoggerPort audit;
  private ServerIconOwnership ownership;

  @BeforeEach
  void setUp() {
    servers = mock(ServerRepositoryPort.class);
    when(servers.findByIdForUpdate(SERVER_ID)).thenReturn(Optional.of(server()));
    uploads = mock(ServerIconUploadRepositoryPort.class);
    when(uploads.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    storage = mock(ServerIconImageStoragePort.class);
    when(storage.readUrl(any()))
        .thenAnswer(
            invocation ->
                new SignedServerIconRead(
                    "https://signed/" + invocation.getArgument(0), NOW.plusSeconds(3600)));
    fileCleanup = mock(ServerIconFileCleanup.class);
    audit = mock(ModerationAuditLoggerPort.class);
    ownership = new ServerIconOwnership(servers);
  }

  @Test
  void onlyTheOwnerCanChangeTheIcon() {
    assertThatThrownBy(() -> ownership.requireOwner(SERVER_ID, MEMBER))
        .isInstanceOf(ServerAccessDeniedException.class);
    assertThatThrownBy(() -> ownership.requireOwner(UUID.randomUUID(), OWNER))
        .isInstanceOf(ServerNotFoundException.class);
    assertThat(ownership.requireOwner(SERVER_ID, " Mateo ")).isEqualTo(OWNER);
  }

  @Test
  void requestsAnUploadWithTheCropAndTheSignedExpiry() {
    var signed = new SignedServerIconUpload("https://signed/put", Map.of(), NOW.plusSeconds(600));
    when(storage.uploadUrl(any(), any())).thenReturn(signed);
    var service = new RequestServerIconUploadService(ownership, uploads, storage, CLOCK);

    var ticket =
        service.execute(
            new RequestServerIconUploadCommand(SERVER_ID, "image/webp", 2048, CROP, OWNER));

    assertThat(ticket.signed()).isEqualTo(signed);
    assertThat(ticket.upload().isPending()).isTrue();
    assertThat(ticket.upload().crop()).isEqualTo(CROP);
    assertThat(ticket.upload().contentType()).isEqualTo("image/webp");
    assertThat(ticket.upload().uploadExpiresAt()).isEqualTo(NOW.plusSeconds(600));
    verify(storage).uploadUrl(eqId(ticket.upload().uploadId()), any());
  }

  @Test
  void rejectsAnInvalidFileBeforeSigning() {
    var service = new RequestServerIconUploadService(ownership, uploads, storage, CLOCK);

    assertThatThrownBy(
            () ->
                service.execute(
                    new RequestServerIconUploadCommand(SERVER_ID, "image/gif", 10, CROP, OWNER)))
        .isInstanceOf(ServerIconImageFormatInvalidException.class);
    assertThatThrownBy(
            () ->
                service.execute(
                    new RequestServerIconUploadCommand(SERVER_ID, "image/png", 10, CROP, MEMBER)))
        .isInstanceOf(ServerAccessDeniedException.class);
    verify(storage, never()).uploadUrl(any(), any());
    verify(uploads, never()).save(any());
  }

  @Test
  void anApprovalReplacesTheCurrentIconAndAuditsTheChange() {
    var previous = current(NOW.minusSeconds(60));
    var upload = pending(NOW);
    when(uploads.findByIdForUpdate(upload.uploadId())).thenReturn(Optional.of(upload));
    when(uploads.findCurrentByServerIdForUpdate(SERVER_ID)).thenReturn(Optional.of(previous));

    validation().execute(approval(upload));

    var order = inOrder(uploads, fileCleanup);
    order.verify(uploads).save(previous.discard());
    order.verify(fileCleanup).request(previous.discard(), ServerIconFileDeletion.REPLACED);
    ArgumentCaptor<ServerIconUpload> saved = ArgumentCaptor.forClass(ServerIconUpload.class);
    order.verify(uploads).save(saved.capture());
    assertThat(saved.getValue().isCurrent()).isTrue();
    assertThat(saved.getValue().imageObject()).isEqualTo("server-icons/" + upload.uploadId());
    ArgumentCaptor<ModerationAuditEntry> entry =
        ArgumentCaptor.forClass(ModerationAuditEntry.class);
    verify(audit).log(entry.capture());
    assertThat(entry.getValue().action()).isEqualTo(ModerationAction.SERVER_ICON_UPDATED);
    assertThat(entry.getValue().actor()).isEqualTo(OWNER);
    assertThat(entry.getValue().serverId()).isEqualTo(SERVER_ID);
  }

  @Test
  void theFirstApprovalBecomesTheIcon() {
    var upload = pending(NOW);
    when(uploads.findByIdForUpdate(upload.uploadId())).thenReturn(Optional.of(upload));
    when(uploads.findCurrentByServerIdForUpdate(SERVER_ID)).thenReturn(Optional.empty());

    validation().execute(approval(upload));

    ArgumentCaptor<ServerIconUpload> saved = ArgumentCaptor.forClass(ServerIconUpload.class);
    verify(uploads).save(saved.capture());
    assertThat(saved.getValue().isCurrent()).isTrue();
    verify(fileCleanup, never()).request(any(), any());
  }

  @Test
  void anApprovalOlderThanTheCurrentIconIsDiscarded() {
    var newer = current(NOW);
    var older = pending(NOW.minusSeconds(60));
    when(uploads.findByIdForUpdate(older.uploadId())).thenReturn(Optional.of(older));
    when(uploads.findCurrentByServerIdForUpdate(SERVER_ID)).thenReturn(Optional.of(newer));

    validation().execute(approval(older));

    ArgumentCaptor<ServerIconUpload> saved = ArgumentCaptor.forClass(ServerIconUpload.class);
    verify(uploads).save(saved.capture());
    assertThat(saved.getValue().status()).isEqualTo(ServerIconStatus.DISCARDED);
    verify(fileCleanup).request(saved.getValue(), ServerIconFileDeletion.OUTDATED);
    verify(audit, never()).log(any());
  }

  @Test
  void aRejectionRequestsTheDeletionOfThePendingFile() {
    var upload = pending(NOW);
    when(uploads.findByIdForUpdate(upload.uploadId())).thenReturn(Optional.of(upload));

    validation()
        .execute(
            new ApplyServerIconValidationCommand(
                upload.uploadId(), false, null, null, 0, "INVALID_IMAGE"));

    ArgumentCaptor<ServerIconUpload> saved = ArgumentCaptor.forClass(ServerIconUpload.class);
    verify(uploads).save(saved.capture());
    assertThat(saved.getValue().status()).isEqualTo(ServerIconStatus.REJECTED);
    assertThat(saved.getValue().rejectionReason()).isEqualTo("INVALID_IMAGE");
    verify(fileCleanup).request(saved.getValue(), ServerIconFileDeletion.REJECTED);
    verify(servers, never()).findByIdForUpdate(any());
  }

  @Test
  void ignoresResultsForUploadsThatAreNoLongerPending() {
    var cancelled = pending(NOW).cancel();
    when(uploads.findByIdForUpdate(cancelled.uploadId())).thenReturn(Optional.of(cancelled));

    validation().execute(approval(cancelled));
    validation().execute(approval(pending(NOW)));

    verify(uploads, never()).save(any());
    verify(fileCleanup, never()).request(any(), any());
  }

  @Test
  void recordsTheThumbnailOfApprovedOrDiscardedUploadsOnly() {
    var icon = current(NOW);
    var discarded = current(NOW).discard();
    var stillPending = pending(NOW);
    when(uploads.findByIdForUpdate(icon.uploadId())).thenReturn(Optional.of(icon));
    when(uploads.findByIdForUpdate(discarded.uploadId())).thenReturn(Optional.of(discarded));
    when(uploads.findByIdForUpdate(stillPending.uploadId())).thenReturn(Optional.of(stillPending));
    var service = new ApplyServerIconThumbnailService(uploads);

    service.execute(
        new ApplyServerIconThumbnailCommand(icon.uploadId(), true, "thumbnails/a.webp"));
    service.execute(new ApplyServerIconThumbnailCommand(discarded.uploadId(), false, null));
    service.execute(new ApplyServerIconThumbnailCommand(stillPending.uploadId(), true, "t"));

    verify(uploads).save(icon.withThumbnail(true, "thumbnails/a.webp"));
    verify(uploads).save(discarded.withThumbnail(false, null));
    verify(uploads, never()).save(stillPending.withThumbnail(true, "t"));
    assertThat(icon.withThumbnail(true, "thumbnails/a.webp").thumbnailState())
        .isEqualTo(ServerIconThumbnailState.AVAILABLE);
  }

  @Test
  void removingTheIconCancelsPendingUploadsAndDiscardsTheCurrentOne() {
    var icon = current(NOW.minusSeconds(60));
    var waiting = pending(NOW);
    when(uploads.findPendingByServerIdForUpdate(SERVER_ID)).thenReturn(List.of(waiting));
    when(uploads.findCurrentByServerIdForUpdate(SERVER_ID)).thenReturn(Optional.of(icon));

    remove().execute(SERVER_ID, OWNER);

    verify(fileCleanup).request(waiting.cancel(), ServerIconFileDeletion.CANCELLED);
    verify(fileCleanup).request(icon.discard(), ServerIconFileDeletion.REMOVED);
    ArgumentCaptor<ModerationAuditEntry> entry =
        ArgumentCaptor.forClass(ModerationAuditEntry.class);
    verify(audit).log(entry.capture());
    assertThat(entry.getValue().action()).isEqualTo(ModerationAction.SERVER_ICON_REMOVED);
  }

  @Test
  void removingWithoutAnIconDoesNothing() {
    when(uploads.findPendingByServerIdForUpdate(SERVER_ID)).thenReturn(List.of());
    when(uploads.findCurrentByServerIdForUpdate(SERVER_ID)).thenReturn(Optional.empty());

    remove().execute(SERVER_ID, OWNER);

    verify(uploads, never()).save(any());
    verify(audit, never()).log(any());
    assertThatThrownBy(() -> remove().execute(SERVER_ID, MEMBER))
        .isInstanceOf(ServerAccessDeniedException.class);
  }

  @Test
  void updatesTheCropOfTheCurrentIconOnly() {
    var icon = current(NOW);
    when(uploads.findCurrentByServerIdForUpdate(SERVER_ID)).thenReturn(Optional.of(icon));
    var nextCrop = new IconCrop(512, 512, 5000, 5000, 5000);
    var service =
        new UpdateServerIconCropService(
            ownership, uploads, new ServerIconViews(storage), audit, CLOCK);

    var view =
        service.execute(
            new UpdateServerIconCropCommand(SERVER_ID, icon.uploadId(), nextCrop, OWNER));

    assertThat(view.crop()).isEqualTo(nextCrop);
    assertThat(view.uploadId()).isEqualTo(icon.uploadId());
    verify(uploads).save(icon.withCrop(nextCrop));
    verify(audit).log(any());
    assertThatThrownBy(
            () ->
                service.execute(
                    new UpdateServerIconCropCommand(SERVER_ID, UUID.randomUUID(), nextCrop, OWNER)))
        .isInstanceOf(ServerIconNotFoundException.class);
  }

  private ApplyServerIconValidationService validation() {
    return new ApplyServerIconValidationService(ownership, uploads, fileCleanup, audit, CLOCK);
  }

  private RemoveServerIconService remove() {
    return new RemoveServerIconService(ownership, uploads, fileCleanup, audit, CLOCK);
  }

  private static ApplyServerIconValidationCommand approval(ServerIconUpload upload) {
    return new ApplyServerIconValidationCommand(
        upload.uploadId(), true, "server-icons/" + upload.uploadId(), "image/png", 10, null);
  }

  private static UUID eqId(UUID id) {
    return org.mockito.ArgumentMatchers.eq(id);
  }
}
