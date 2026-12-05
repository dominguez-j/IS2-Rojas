package com.discordia.bis.application.usecase.avatarUrl.prepareUpload;

import com.discordia.bis.application.model.AvatarUploadReservation;
import java.util.UUID;

/** Crea o recupera la reserva durable de una carga de avatar. */
public interface ReserveAvatarUploadUseCase {
  /**
   * Confirma una reserva por par propietario/clave antes de firmar la URL.
   *
   * @param owner username canónico recibido de User Service
   * @param idempotencyKey clave estable para reintentos de la misma preparación
   * @param contentType MIME declarado, limitado a PNG, JPEG o WebP
   * @return reserva confirmada con su vencimiento original
   * @throws com.discordia.bis.application.exception.InvalidAvatarUrlRequest si los datos son
   *     inválidos
   * @throws com.discordia.bis.application.exception.AvatarReservationConflict si la clave cambió de
   *     contenido
   * @throws com.discordia.bis.application.exception.ExpiredAvatarReservation si la reserva venció
   * @throws com.discordia.bis.application.exception.PersistenceFailure ante un fallo técnico
   */
  AvatarUploadReservation reserve(String owner, UUID idempotencyKey, String contentType);
}
