package com.discordia.server.application.usecase.emoji;

import com.discordia.server.application.port.out.EmojiFileDeletionRepositoryPort;
import com.discordia.server.application.port.out.EmojiFileDeletionRequestPort;
import com.discordia.server.domain.model.EmojiFileDeletion;
import com.discordia.server.domain.model.ServerEmoji;
import java.time.Clock;
import org.springframework.stereotype.Service;

/**
 * Registra la baja de los archivos de un emoji y la pide al servicio de imágenes, dentro de la
 * transacción del cambio que la origina: si ese cambio se deshace, tampoco queda la baja. Hay una
 * sola por emoji, así que pedirla dos veces (p. ej. un rechazado cuyo servidor después se borra) no
 * la duplica.
 */
@Service
public class EmojiFileCleanup {

  public static final String REJECTED = "REJECTED";
  public static final String EXPIRED = "EXPIRED";
  public static final String SERVER_DELETED = "SERVER_DELETED";

  private final EmojiFileDeletionRepositoryPort deletions;
  private final EmojiFileDeletionRequestPort requests;
  private final Clock clock;

  public EmojiFileCleanup(
      EmojiFileDeletionRepositoryPort deletions,
      EmojiFileDeletionRequestPort requests,
      Clock clock) {
    this.deletions = deletions;
    this.requests = requests;
    this.clock = clock;
  }

  public void request(ServerEmoji emoji, String reason) {
    if (deletions.existsByEmojiId(emoji.emojiId())) return;
    requests.request(deletions.save(EmojiFileDeletion.requested(emoji, reason, clock.instant())));
  }
}
