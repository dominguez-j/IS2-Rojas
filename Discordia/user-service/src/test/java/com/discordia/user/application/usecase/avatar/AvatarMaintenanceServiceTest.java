package com.discordia.user.application.usecase.avatar;

import static com.discordia.user.AvatarTestFixtures.NOW;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.user.application.command.expireavatarupload.*;
import com.discordia.user.application.command.retryavatardeletion.*;
import com.discordia.user.domain.port.out.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class AvatarMaintenanceServiceTest {
  private final AvatarUploadRepositoryPort uploads = mock(AvatarUploadRepositoryPort.class);
  private final AvatarDeletionRepositoryPort deletions = mock(AvatarDeletionRepositoryPort.class);
  private final ExpireAvatarUploadCommandHandler expire =
      mock(ExpireAvatarUploadCommandHandler.class);
  private final RetryAvatarDeletionCommandHandler retry =
      mock(RetryAvatarDeletionCommandHandler.class);
  private final AvatarMaintenanceService service =
      new AvatarMaintenanceService(
          uploads, deletions, expire, retry, Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void processesBoundedBatchesThroughInjectedTransactionalCommands() {
    UUID upload = UUID.randomUUID();
    UUID deletion = UUID.randomUUID();
    when(uploads.findUnconfirmedDue(NOW, 7)).thenReturn(List.of(upload));
    when(deletions.findDue(NOW, 5)).thenReturn(List.of(deletion));
    service.expireUploadAttemptsPastConfirmationDeadline(7);
    service.requestNextExecutionCycleForDueAvatarDeletions(5);
    verify(expire).handle(new ExpireAvatarUploadCommand(upload));
    verify(retry).handle(new RetryAvatarDeletionCommand(deletion));
  }

  @Test
  void rejectsInvalidLimitsWithoutRepositoryAccess() {
    assertThatThrownBy(() -> service.expireUploadAttemptsPastConfirmationDeadline(0))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.requestNextExecutionCycleForDueAvatarDeletions(-1))
        .isInstanceOf(IllegalArgumentException.class);
    verifyNoInteractions(uploads, deletions, expire, retry);
  }
}
