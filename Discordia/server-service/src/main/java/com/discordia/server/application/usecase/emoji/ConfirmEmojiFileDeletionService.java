package com.discordia.server.application.usecase.emoji;

import com.discordia.server.application.command.emoji.ConfirmEmojiFileDeletionCommand;
import com.discordia.server.application.port.in.emoji.ConfirmEmojiFileDeletionUseCase;
import com.discordia.server.application.port.out.EmojiFileDeletionRepositoryPort;
import java.time.Clock;
import org.springframework.stereotype.Service;

/**
 * Registra que el servicio de imágenes terminó una baja. Es idempotente, porque la confirmación
 * puede llegar repetida; una que no corresponde a ninguna baja conocida, o que no coincide con su
 * emoji o con un número pedido, se rechaza en vez de darla por buena.
 */
@Service
public class ConfirmEmojiFileDeletionService implements ConfirmEmojiFileDeletionUseCase {

  private final EmojiFileDeletionRepositoryPort deletions;
  private final Clock clock;

  public ConfirmEmojiFileDeletionService(EmojiFileDeletionRepositoryPort deletions, Clock clock) {
    this.deletions = deletions;
    this.clock = clock;
  }

  @Override
  public void execute(ConfirmEmojiFileDeletionCommand command) {
    var deletion =
        deletions
            .findByIdForUpdate(command.deletionId())
            .filter(found -> found.emojiId().equals(command.emojiId()))
            .orElseThrow(() -> new IllegalArgumentException("Unknown emoji file deletion"));
    if (deletion.isCompleted()) return;
    deletions.save(deletion.complete(command.requestNo(), clock.instant()));
  }
}
