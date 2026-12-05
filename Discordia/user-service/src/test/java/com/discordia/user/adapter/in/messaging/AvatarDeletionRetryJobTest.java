package com.discordia.user.adapter.in.messaging;

import static org.mockito.Mockito.*;

import com.discordia.user.application.port.in.AvatarMaintenanceUseCase;
import com.discordia.user.configuration.secrets.AvatarConfigVault;
import org.junit.jupiter.api.Test;

class AvatarDeletionRetryJobTest {
  @Test
  void delegatesBoundedWorkOnlyWhenEnabled() {
    var maintenance = mock(AvatarMaintenanceUseCase.class);
    var vault = mock(AvatarConfigVault.class);
    var job = new AvatarDeletionRetryJob(maintenance, vault);
    job.retryPending();
    verifyNoInteractions(maintenance);
    when(vault.deletionRetryEnabled()).thenReturn(true);
    when(vault.jobBatchSize()).thenReturn(100);
    job.retryPending();
    verify(maintenance).requestNextExecutionCycleForDueAvatarDeletions(100);
  }
}
