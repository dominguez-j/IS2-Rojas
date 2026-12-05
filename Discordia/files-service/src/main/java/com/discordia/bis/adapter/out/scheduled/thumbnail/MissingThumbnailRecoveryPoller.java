package com.discordia.bis.adapter.out.scheduled.thumbnail;

import com.discordia.bis.adapter.service.ThumbnailAdapterService;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.result.PollingRegistrationResult;
import jakarta.annotation.PreDestroy;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Cierra el registro del barrido; no contiene selección ni admisión de imágenes. */
@Component
@ConditionalOnProperty(name = "bis.thumbnail.recovery.enabled", havingValue = "true")
public final class MissingThumbnailRecoveryPoller implements AutoCloseable {
  private final PollingRegistrationResult registration;

  public MissingThumbnailRecoveryPoller(ThumbnailAdapterService service, ConfigVault config) {
    registration = service.startMissingThumbnailRecovery(config.thumbnailPollInterval());
  }

  @Override
  @PreDestroy
  public void close() {
    registration.close();
  }
}
