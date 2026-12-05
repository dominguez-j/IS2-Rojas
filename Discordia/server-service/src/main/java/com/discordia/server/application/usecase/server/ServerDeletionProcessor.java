package com.discordia.server.application.usecase.server;

import com.discordia.server.application.port.out.ServerDeletionCleanupPort;
import com.discordia.server.application.port.out.ServerDeletionJobPort;
import com.discordia.server.application.port.out.ServerEmojiRepositoryPort;
import com.discordia.server.application.port.out.ServerIconUploadRepositoryPort;
import com.discordia.server.application.result.server.ServerDeletionJob;
import com.discordia.server.application.usecase.emoji.EmojiFileCleanup;
import com.discordia.server.application.usecase.icon.ServerIconFileCleanup;
import com.discordia.server.domain.model.ServerIconFileDeletion;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class ServerDeletionProcessor {

  private final ServerDeletionJobPort jobs;
  private final ServerDeletionCleanupPort cleanup;
  private final ServerEmojiRepositoryPort emojis;
  private final EmojiFileCleanup emojiFiles;
  private final ServerIconUploadRepositoryPort icons;
  private final ServerIconFileCleanup iconFiles;
  private final Clock clock;

  /**
   * Las bajas de archivos de los emojis y los íconos se registran antes del borrado definitivo, en
   * la misma transacción: el cascade elimina sus filas y después ya no se sabría cuáles eran.
   */
  @Transactional
  public void process(ServerDeletionJob job) {
    emojis
        .findAllByServerId(job.serverId())
        .forEach(emoji -> emojiFiles.request(emoji, EmojiFileCleanup.SERVER_DELETED));
    icons
        .findAllByServerId(job.serverId())
        .forEach(icon -> iconFiles.request(icon, ServerIconFileDeletion.SERVER_DELETED));
    cleanup.hardDeleteServer(job.serverId());

    if (!jobs.markCompleted(job.jobId(), job.claimToken(), clock.instant())) {
      log.warn(
          "server_deletion_lease_lost_on_completion jobId={} serverId={}",
          job.jobId(),
          job.serverId());
    }
  }
}
