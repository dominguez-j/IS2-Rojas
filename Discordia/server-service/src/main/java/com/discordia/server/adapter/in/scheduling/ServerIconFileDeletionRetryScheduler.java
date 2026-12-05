package com.discordia.server.adapter.in.scheduling;

import com.discordia.server.application.service.ServerIconApplicationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Vuelve a pedir al servicio de imágenes las bajas de archivos de íconos sin confirmar. */
@Component
@RequiredArgsConstructor
@Slf4j
public class ServerIconFileDeletionRetryScheduler {

  private final ServerIconApplicationService icons;

  @Scheduled(fixedDelayString = "${server-icons.deletion-retry-poll-ms:60000}")
  public void retryUnconfirmed() {
    try {
      int retried = icons.retryFileDeletions();
      if (retried > 0) {
        log.info("server_icon_file_deletions_retried count={}", retried);
      }
    } catch (Exception exception) {
      log.warn("server_icon_file_deletion_retry_failed", exception);
    }
  }
}
