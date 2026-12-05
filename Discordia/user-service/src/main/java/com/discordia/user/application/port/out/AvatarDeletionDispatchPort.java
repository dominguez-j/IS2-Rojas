package com.discordia.user.application.port.out;

import com.discordia.user.domain.model.AvatarDeletion;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Registra y consulta mensajes durables de baja, sin publicar directamente al broker. */
public interface AvatarDeletionDispatchPort {
  /**
   * Inserta la solicitud inmutable en avatar_outbox dentro de la transacción del llamador.
   *
   * @param deletion obligación y número de ejecución que se emitirán
   */
  void enqueue(AvatarDeletion deletion);

  /**
   * Consulta si se consolidó el confirm AMQP; no implica borrado físico.
   *
   * @param eventId identidad del mensaje actual
   * @return fecha de publicación confirmada; vacío si no existe o aún no se confirmó
   */
  Optional<Instant> publishedAt(UUID eventId);

  /**
   * Comprueba que el número esté registrado en avatar_outbox o en un evento legacy vinculado por
   * avatar_outbox_legacy_source. No presupone que todos los números menores existan.
   *
   * @param deletionId obligación exacta
   * @param requestNumber número incluido en la confirmación
   * @return true únicamente si existe una solicitud durable de ese número para esa obligación
   */
  boolean wasRequested(UUID deletionId, long requestNumber);
}
