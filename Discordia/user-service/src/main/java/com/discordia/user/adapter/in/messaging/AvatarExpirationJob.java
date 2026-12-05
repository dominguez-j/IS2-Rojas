package com.discordia.user.adapter.in.messaging;

import com.discordia.user.application.port.in.AvatarMaintenanceUseCase;
import com.discordia.user.configuration.secrets.AvatarConfigVault;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public final class AvatarExpirationJob {
  private final AvatarMaintenanceUseCase avatarMaintenanceUseCase;
  private final AvatarConfigVault avatarConfiguration;

  @Scheduled(fixedDelayString = "#{@avatarConfigVault.expirationPollMs()}")
  public void expireUploadAttemptsPastConfirmationDeadline() {
    if (!avatarConfiguration.expirationEnabled()) return;
    avatarMaintenanceUseCase.expireUploadAttemptsPastConfirmationDeadline(
        avatarConfiguration.jobBatchSize());
  }
}
