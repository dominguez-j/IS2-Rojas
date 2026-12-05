package com.discordia.server.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/**
 * Obligación de borrar los archivos de un intento de ícono (pendiente, aprobado y miniatura). La
 * ejecuta el servicio de imágenes; este servicio la conserva hasta recibir la confirmación y, si no
 * llega, la vuelve a pedir con un número mayor. Sobrevive a la fila del intento: al borrar el
 * servidor, sus íconos se eliminan en cascada pero los archivos todavía hay que limpiarlos.
 */
public record ServerIconFileDeletion(
    UUID deletionId,
    UUID uploadId,
    UUID serverId,
    String reason,
    Instant notBefore,
    long requestNo,
    Instant requestedAt,
    Instant completedAt) {

  public static final String REJECTED = "REJECTED";
  public static final String EXPIRED = "EXPIRED";
  public static final String CANCELLED = "CANCELLED";
  public static final String REPLACED = "REPLACED";
  public static final String OUTDATED = "OUTDATED";
  public static final String REMOVED = "REMOVED";
  public static final String SERVER_DELETED = "SERVER_DELETED";

  /**
   * Margen después del vencimiento de la URL de carga: un {@code PUT} que empezó en el último
   * momento todavía puede terminar, y borrar antes dejaría su archivo en el bucket.
   */
  public static final Duration UPLOAD_SAFETY = Duration.ofMinutes(1);

  public ServerIconFileDeletion {
    // El servicio de imágenes compara la fecha con microsegundos: un reintento tiene que mandar
    // exactamente la misma, o lo toma como una solicitud distinta.
    notBefore = notBefore.truncatedTo(ChronoUnit.MICROS);
  }

  public static ServerIconFileDeletion requested(
      ServerIconUpload upload, String reason, Instant now) {
    return new ServerIconFileDeletion(
        UUID.randomUUID(),
        upload.uploadId(),
        upload.serverId(),
        reason,
        upload.uploadExpiresAt().plus(UPLOAD_SAFETY),
        1,
        now,
        null);
  }

  public boolean isCompleted() {
    return completedAt != null;
  }

  /**
   * Nueva solicitud de la misma baja: conserva identidad, motivo y fecha, con el número siguiente.
   */
  public ServerIconFileDeletion retry(Instant now) {
    return new ServerIconFileDeletion(
        deletionId, uploadId, serverId, reason, notBefore, requestNo + 1, now, null);
  }

  /**
   * Registra la confirmación. Puede confirmar un número anterior al último pedido, pero no uno que
   * nunca se pidió; una confirmación repetida no cambia nada.
   */
  public ServerIconFileDeletion complete(long confirmedRequestNo, Instant now) {
    if (confirmedRequestNo < 1 || confirmedRequestNo > requestNo) {
      throw new IllegalArgumentException("Confirmation for a request that was never sent");
    }
    if (isCompleted()) return this;
    return new ServerIconFileDeletion(
        deletionId, uploadId, serverId, reason, notBefore, requestNo, requestedAt, now);
  }
}
