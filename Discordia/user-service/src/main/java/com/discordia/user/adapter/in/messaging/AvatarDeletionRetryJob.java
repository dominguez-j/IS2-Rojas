package com.discordia.user.adapter.in.messaging;

import com.discordia.user.application.port.in.AvatarMaintenanceUseCase;
import com.discordia.user.configuration.secrets.AvatarConfigVault;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public final class AvatarDeletionRetryJob {
  private final AvatarMaintenanceUseCase avatarMaintenanceUseCase;
  private final AvatarConfigVault avatarConfiguration;

  @Scheduled(fixedDelayString = "#{@avatarConfigVault.deletionPollMs()}")
  public void retryPending() {
    if (!avatarConfiguration.deletionRetryEnabled()) return;
    avatarMaintenanceUseCase.requestNextExecutionCycleForDueAvatarDeletions(
        avatarConfiguration.jobBatchSize());
  }
}
