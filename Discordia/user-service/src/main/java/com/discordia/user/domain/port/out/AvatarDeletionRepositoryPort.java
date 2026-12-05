package com.discordia.user.domain.port.out;

import com.discordia.user.domain.model.AvatarDeletion;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistencia de obligaciones de limpieza; no ejecuta borrados ni publica mensajes. */
public interface AvatarDeletionRepositoryPort {
  /**
   * @param deletionId identidad histórica o nueva de la obligación
   * @return obligación persistida; vacío si no existe, sin tomar lock
   */
  Optional<AvatarDeletion> findById(UUID deletionId);

  /**
   * Busca una obligación no retirada para reutilizar su identidad, incluso si está completada.
   *
   * @param uploadId carga exacta
   * @return primera por deletion_id; vacío si no hay obligaciones no retiradas
   */
  Optional<AvatarDeletion> findByUploadId(UUID uploadId);

  /**
   * Debe ejecutarse dentro de la transacción que cambiará la obligación.
   *
   * @param deletionId identidad de baja
   * @return obligación bloqueada; vacío si no existe o fue retirada por migración
   */
  Optional<AvatarDeletion> lockById(UUID deletionId);

  /**
   * Busca pendientes no retiradas cuyo retry_after llegó y cuyo mensaje actual tiene published_at
   * en avatar_outbox. No reserva ni inicia ciclos.
   *
   * @param now hora de revisión
   * @param limit máximo positivo del lote
   * @return identidades elegibles; vacío si ninguna cumple ambas condiciones
   */
  List<UUID> findDue(Instant now, int limit);

  /**
   * Inserta o actualiza sin borrar el alcance histórico ni modificar el outbox.
   *
   * @param deletion obligación válida; requiere la transacción del llamador
   */
  void save(AvatarDeletion deletion);
}
