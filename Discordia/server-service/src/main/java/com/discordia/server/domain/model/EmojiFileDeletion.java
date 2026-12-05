package com.discordia.server.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/**
 * Obligación de borrar los archivos de un emoji en los buckets. La ejecuta el servicio de imágenes;
 * este servicio la conserva hasta recibir la confirmación y, si no llega, la vuelve a pedir con un
 * número mayor. Sobrevive a la fila del emoji: al borrar el servidor, los emojis se eliminan en
 * cascada pero sus archivos todavía hay que limpiarlos.
 *
 * <p>Un emoji dado de baja por su servidor no tiene obligación: su imagen se conserva a propósito
 * para que los mensajes viejos la sigan mostrando.
 */
public record EmojiFileDeletion(
    UUID deletionId,
    UUID emojiId,
    UUID serverId,
    String reason,
    Instant notBefore,
    long requestNo,
    Instant requestedAt,
    Instant completedAt) {

  /**
   * Margen después del vencimiento de la URL de carga: un {@code PUT} que empezó en el último
   * momento todavía puede terminar, y borrar antes dejaría su archivo en el bucket.
   */
  public static final Duration UPLOAD_SAFETY = Duration.ofMinutes(1);

  public EmojiFileDeletion {
    // El servicio de imágenes compara la fecha con microsegundos: un reintento tiene que mandar
    // exactamente la misma, o lo toma como una solicitud distinta.
    notBefore = notBefore.truncatedTo(ChronoUnit.MICROS);
  }

  public static EmojiFileDeletion requested(ServerEmoji emoji, String reason, Instant now) {
    return new EmojiFileDeletion(
        UUID.randomUUID(),
        emoji.emojiId(),
        emoji.serverId(),
        reason,
        emoji.uploadExpiresAt().plus(UPLOAD_SAFETY),
        1,
        now,
        null);
  }

  public boolean isCompleted() {
    return completedAt != null;
  }

  /**
   * Nueva solicitud del mismo borrado: conserva identidad, motivo y fecha, con el número siguiente.
   */
  public EmojiFileDeletion retry(Instant now) {
    return new EmojiFileDeletion(
        deletionId, emojiId, serverId, reason, notBefore, requestNo + 1, now, null);
  }

  /**
   * Registra la confirmación. Puede confirmar un número anterior al último pedido, pero no uno que
   * nunca se pidió; una confirmación repetida no cambia nada.
   */
  public EmojiFileDeletion complete(long confirmedRequestNo, Instant now) {
    if (confirmedRequestNo < 1 || confirmedRequestNo > requestNo) {
      throw new IllegalArgumentException("Confirmation for a request that was never sent");
    }
    if (isCompleted()) return this;
    return new EmojiFileDeletion(
        deletionId, emojiId, serverId, reason, notBefore, requestNo, requestedAt, now);
  }
}
