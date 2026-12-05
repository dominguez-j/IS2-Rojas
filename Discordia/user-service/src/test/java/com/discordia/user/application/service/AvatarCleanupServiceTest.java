package com.discordia.user.application.service;

import static com.discordia.user.AvatarTestFixtures.*;
import static com.discordia.user.AvatarVaultTestFixtures.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.user.application.port.out.AvatarDeletionDispatchPort;
import com.discordia.user.domain.model.AvatarDeletion;
import com.discordia.user.domain.port.out.AvatarDeletionRepositoryPort;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AvatarCleanupServiceTest {
  private final AvatarDeletionRepositoryPort repository = mock(AvatarDeletionRepositoryPort.class);
  private final AvatarDeletionDispatchPort dispatch = mock(AvatarDeletionDispatchPort.class);
  private final AvatarCleanupService service =
      new AvatarCleanupService(
          repository, dispatch, Clock.fixed(NOW, ZoneOffset.UTC), Duration.ofHours(24), 60);

  @Test
  void doesNotDeleteAnUploadThatHasNotBeenDiscarded() {
    assertThatThrownBy(() -> service.recordAvatarDeletionAndEnqueueRequest(upload(1)))
        .isInstanceOf(IllegalArgumentException.class);
    verifyNoInteractions(repository, dispatch);
  }

  @Test
  void unknownGenerationsDoNotPreventCleanupAndRepeatedCallsReuseTheObligation() {
    var discarded = upload(1).cancel("REMOVED", NOW);
    assertThat(discarded.validation()).isNull();
    service.recordAvatarDeletionAndEnqueueRequest(discarded);
    var captured = ArgumentCaptor.forClass(AvatarDeletion.class);
    verify(repository).save(captured.capture());
    var deletion = captured.getValue();
    when(repository.findByUploadId(discarded.uploadId())).thenReturn(Optional.of(deletion));
    service.recordAvatarDeletionAndEnqueueRequest(discarded);
    verify(repository, times(1)).save(deletion);
    verify(dispatch, times(1)).enqueue(deletion);
    assertThat(deletion.uploadId()).isEqualTo(discarded.uploadId());
    assertThat(deletion.notBefore()).isEqualTo(discarded.urlExpiresAt().plusSeconds(60));
  }

  @Test
  void reusesHistoricalIdentityInsteadOfCreatingAnotherDeletionForTheSameUpload() {
    var discarded = upload(1).cancel("REMOVED", NOW);
    var historical =
        new AvatarDeletion(
            UUID.randomUUID(),
            discarded.uploadId(),
            "REMOVED",
            discarded.urlExpiresAt().plusSeconds(60),
            4,
            UUID.randomUUID(),
            discarded.confirmationDeadline().plus(Duration.ofDays(1)),
            null);
    when(repository.findByUploadId(discarded.uploadId())).thenReturn(Optional.of(historical));
    service.recordAvatarDeletionAndEnqueueRequest(discarded);
    verify(repository, never()).save(any());
    verifyNoInteractions(dispatch);
  }
}
