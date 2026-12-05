package com.discordia.server.adapter.in.scheduling;

import com.discordia.server.application.service.ServerIconApplicationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Vence las cargas de íconos cuyo archivo no llegó a tiempo y pide borrar lo que haya quedado. */
@Component
@RequiredArgsConstructor
@Slf4j
public class ServerIconUploadExpirationScheduler {

  private final ServerIconApplicationService icons;

  @Scheduled(fixedDelayString = "${server-icons.expiration-poll-ms:60000}")
  public void expirePending() {
    try {
      int expired = icons.expireUploads();
      if (expired > 0) {
        log.info("server_icon_uploads_expired count={}", expired);
      }
    } catch (Exception exception) {
      log.warn("server_icon_upload_expiration_failed", exception);
    }
  }
}
