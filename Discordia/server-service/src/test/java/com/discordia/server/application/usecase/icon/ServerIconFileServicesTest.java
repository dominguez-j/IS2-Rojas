package com.discordia.server.application.usecase.icon;

import static com.discordia.server.application.usecase.icon.IconTestFixtures.CLOCK;
import static com.discordia.server.application.usecase.icon.IconTestFixtures.NOW;
import static com.discordia.server.application.usecase.icon.IconTestFixtures.pending;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.icon.ConfirmServerIconFileDeletionCommand;
import com.discordia.server.application.port.out.ServerIconFileDeletionRepositoryPort;
import com.discordia.server.application.port.out.ServerIconFileDeletionRequestPort;
import com.discordia.server.application.port.out.ServerIconUploadRepositoryPort;
import com.discordia.server.domain.model.ServerIconFileDeletion;
import com.discordia.server.domain.model.ServerIconStatus;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ServerIconFileServicesTest {

  private ServerIconFileDeletionRepositoryPort deletions;
  private ServerIconFileDeletionRequestPort requests;

  @BeforeEach
  void setUp() {
    deletions = mock(ServerIconFileDeletionRepositoryPort.class);
    when(deletions.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    requests = mock(ServerIconFileDeletionRequestPort.class);
  }

  @Test
  void requestsOneDeletionPerUpload() {
    var cleanup = new ServerIconFileCleanup(deletions, requests, CLOCK);
    var upload = pending(NOW);
    var repeated = pending(NOW);
    when(deletions.existsByUploadId(repeated.uploadId())).thenReturn(true);

    cleanup.request(upload, ServerIconFileDeletion.REJECTED);
    cleanup.request(repeated, ServerIconFileDeletion.SERVER_DELETED);

    ArgumentCaptor<ServerIconFileDeletion> requested =
        ArgumentCaptor.forClass(ServerIconFileDeletion.class);
    verify(requests).request(requested.capture());
    assertThat(requested.getValue().uploadId()).isEqualTo(upload.uploadId());
    assertThat(requested.getValue().reason()).isEqualTo(ServerIconFileDeletion.REJECTED);
  }

  @Test
  void expiresAbandonedUploadsAfterTheGraceAndCleansThemUp() {
    var uploads = mock(ServerIconUploadRepositoryPort.class);
    when(uploads.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    var abandoned = pending(NOW.minus(Duration.ofHours(2)));
    when(uploads.findPendingExpiringBefore(
            NOW.minus(ExpireServerIconUploadsService.VALIDATION_GRACE),
            ExpireServerIconUploadsService.BATCH_SIZE))
        .thenReturn(List.of(abandoned));
    var cleanup = mock(ServerIconFileCleanup.class);

    int expired = new ExpireServerIconUploadsService(uploads, cleanup, CLOCK).execute();

    assertThat(expired).isEqualTo(1);
    assertThat(abandoned.expire().status()).isEqualTo(ServerIconStatus.EXPIRED);
    verify(cleanup).request(abandoned.expire(), ServerIconFileDeletion.EXPIRED);
  }

  @Test
  void retriesUnconfirmedDeletionsWithTheNextRequestNumber() {
    var deletion =
        ServerIconFileDeletion.requested(
            pending(NOW), ServerIconFileDeletion.EXPIRED, NOW.minusSeconds(3600));
    when(deletions.findUnconfirmedRequestedBefore(
            NOW.minus(RetryServerIconFileDeletionsService.CONFIRMATION_WAIT),
            RetryServerIconFileDeletionsService.BATCH_SIZE))
        .thenReturn(List.of(deletion));

    int retried = new RetryServerIconFileDeletionsService(deletions, requests, CLOCK).execute();

    assertThat(retried).isEqualTo(1);
    verify(requests).request(deletion.retry(NOW));
  }

  @Test
  void confirmsKnownDeletionsOnceAndRejectsForeignOnes() {
    var deletion =
        ServerIconFileDeletion.requested(pending(NOW), ServerIconFileDeletion.REMOVED, NOW);
    var done = deletion.complete(1, NOW);
    when(deletions.findByIdForUpdate(deletion.deletionId())).thenReturn(Optional.of(deletion));
    var service = new ConfirmServerIconFileDeletionService(deletions, CLOCK);

    service.execute(
        new ConfirmServerIconFileDeletionCommand(deletion.deletionId(), deletion.uploadId(), 1));
    verify(deletions).save(done);

    when(deletions.findByIdForUpdate(deletion.deletionId())).thenReturn(Optional.of(done));
    service.execute(
        new ConfirmServerIconFileDeletionCommand(deletion.deletionId(), deletion.uploadId(), 1));
    verify(deletions).save(any());

    assertThatThrownBy(
            () ->
                service.execute(
                    new ConfirmServerIconFileDeletionCommand(
                        deletion.deletionId(), UUID.randomUUID(), 1)))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
