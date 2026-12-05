package com.discordia.server.application.usecase.emoji;

import com.discordia.server.application.port.in.emoji.ExpireEmojiUploadsUseCase;
import com.discordia.server.application.port.out.ServerEmojiRepositoryPort;
import java.time.Clock;
import java.time.Duration;
import org.springframework.stereotype.Service;

/**
 * Vence los emojis pendientes cuyo archivo no llegó, para liberar su lugar. Espera un margen
 * después de que venció la URL de carga: una subida que terminó en el último segundo todavía tiene
 * que pasar por la validación.
 */
@Service
public class ExpireEmojiUploadsService implements ExpireEmojiUploadsUseCase {

  static final Duration VALIDATION_GRACE = Duration.ofHours(1);
  static final int BATCH_SIZE = 100;

  private final ServerEmojiRepositoryPort emojis;
  private final EmojiFileCleanup fileCleanup;
  private final Clock clock;

  public ExpireEmojiUploadsService(
      ServerEmojiRepositoryPort emojis, EmojiFileCleanup fileCleanup, Clock clock) {
    this.emojis = emojis;
    this.fileCleanup = fileCleanup;
    this.clock = clock;
  }

  /**
   * Además de liberar el lugar, pide borrar el archivo: si la subida terminó tarde, o el servicio
   * de imágenes ya la aprobó cuando el emoji estaba vencido, el archivo quedaría para siempre.
   */
  @Override
  public int execute() {
    var expired =
        emojis.findPendingExpiringBefore(clock.instant().minus(VALIDATION_GRACE), BATCH_SIZE);
    expired.forEach(
        emoji -> fileCleanup.request(emojis.save(emoji.expire()), EmojiFileCleanup.EXPIRED));
    return expired.size();
  }
}
