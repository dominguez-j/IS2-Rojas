package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.AvatarUploadReservation;
import java.util.Optional;
import java.util.UUID;

/** Persiste reservas de carga de avatar con unicidad por propietario y clave de idempotencia. */
public interface AvatarUploadReservationRepository {
  /**
   * Inserta la reserva si el par propietario/clave no existe, sin modificar una fila previa.
   *
   * @param candidate reserva validada, dentro de una transacción de escritura activa
   * @throws com.discordia.bis.application.exception.PersistenceFailure ante un fallo técnico
   */
  void insertIfAbsent(AvatarUploadReservation candidate);

  /**
   * Lee la reserva del par propietario/clave en la transacción del llamador.
   *
   * @param owner username canónico recibido de User Service
   * @param idempotencyKey clave de una misma preparación
   * @return reserva almacenada, o vacío si el par no existe
   * @throws com.discordia.bis.application.exception.PersistenceFailure ante un fallo técnico
   */
  Optional<AvatarUploadReservation> find(String owner, UUID idempotencyKey);
}
