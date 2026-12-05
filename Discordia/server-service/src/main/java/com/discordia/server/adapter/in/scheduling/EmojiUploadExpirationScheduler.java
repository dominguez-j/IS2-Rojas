package com.discordia.server.adapter.in.scheduling;

import com.discordia.server.application.service.ServerEmojiApplicationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Libera los lugares de emojis pendientes cuyo archivo no llegó a tiempo. */
@Component
@RequiredArgsConstructor
@Slf4j
public class EmojiUploadExpirationScheduler {

  private final ServerEmojiApplicationService emojis;

  @Scheduled(fixedDelayString = "${emojis.validation.expiration-poll-ms:60000}")
  public void expirePending() {
    try {
      int expired = emojis.expireUploads();
      if (expired > 0) {
        log.info("emoji_uploads_expired count={}", expired);
      }
    } catch (Exception exception) {
      log.warn("emoji_upload_expiration_failed", exception);
    }
  }
}
