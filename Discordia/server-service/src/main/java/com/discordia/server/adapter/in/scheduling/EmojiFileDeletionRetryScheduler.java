package com.discordia.server.adapter.in.scheduling;

import com.discordia.server.application.service.ServerEmojiApplicationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Vuelve a pedir al servicio de imágenes las bajas de archivos de emojis sin confirmar. */
@Component
@RequiredArgsConstructor
@Slf4j
public class EmojiFileDeletionRetryScheduler {

  private final ServerEmojiApplicationService emojis;

  @Scheduled(fixedDelayString = "${emojis.deletion.retry-poll-ms:60000}")
  public void retryUnconfirmed() {
    try {
      int retried = emojis.retryFileDeletions();
      if (retried > 0) {
        log.info("emoji_file_deletions_retried count={}", retried);
      }
    } catch (Exception exception) {
      log.warn("emoji_file_deletion_retry_failed", exception);
    }
  }
}
