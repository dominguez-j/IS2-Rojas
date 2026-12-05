package com.discordia.server.application.usecase.emoji;

import com.discordia.server.application.port.in.emoji.RetryEmojiFileDeletionsUseCase;
import com.discordia.server.application.port.out.EmojiFileDeletionRepositoryPort;
import com.discordia.server.application.port.out.EmojiFileDeletionRequestPort;
import java.time.Clock;
import java.time.Duration;
import org.springframework.stereotype.Service;

/**
 * Vuelve a pedir las bajas sin confirmar. El servicio de imágenes se rinde tras cinco fallos
 * técnicos por ciclo (unos dos minutos y medio) y espera que el emisor pida otro ciclo; la espera
 * es holgada para no reiniciar una baja que todavía está en curso.
 */
@Service
public class RetryEmojiFileDeletionsService implements RetryEmojiFileDeletionsUseCase {

  static final Duration CONFIRMATION_WAIT = Duration.ofMinutes(15);
  static final int BATCH_SIZE = 100;

  private final EmojiFileDeletionRepositoryPort deletions;
  private final EmojiFileDeletionRequestPort requests;
  private final Clock clock;

  public RetryEmojiFileDeletionsService(
      EmojiFileDeletionRepositoryPort deletions,
      EmojiFileDeletionRequestPort requests,
      Clock clock) {
    this.deletions = deletions;
    this.requests = requests;
    this.clock = clock;
  }

  @Override
  public int execute() {
    var now = clock.instant();
    var unconfirmed =
        deletions.findUnconfirmedRequestedBefore(now.minus(CONFIRMATION_WAIT), BATCH_SIZE);
    unconfirmed.forEach(deletion -> requests.request(deletions.save(deletion.retry(now))));
    return unconfirmed.size();
  }
}
