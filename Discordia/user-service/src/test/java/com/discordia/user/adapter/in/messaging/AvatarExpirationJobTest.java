package com.discordia.user.adapter.in.messaging;

import static org.mockito.Mockito.*;

import com.discordia.user.application.port.in.AvatarMaintenanceUseCase;
import com.discordia.user.configuration.secrets.AvatarConfigVault;
import org.junit.jupiter.api.Test;

class AvatarExpirationJobTest {
  @Test
  void delegatesBoundedWorkOnlyWhenEnabled() {
    var maintenance = mock(AvatarMaintenanceUseCase.class);
    var secrets = mock(AvatarConfigVault.class);
    var job = new AvatarExpirationJob(maintenance, secrets);
    job.expireUploadAttemptsPastConfirmationDeadline();
    verifyNoInteractions(maintenance);
    when(secrets.expirationEnabled()).thenReturn(true);
    when(secrets.jobBatchSize()).thenReturn(100);
    job.expireUploadAttemptsPastConfirmationDeadline();
    verify(maintenance).expireUploadAttemptsPastConfirmationDeadline(100);
  }
}
