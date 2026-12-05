package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.valueObject.OutboxEntry;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistencia de eventos. Los commands coordinan estos cambios con el reclamo de la tarea en una
 * transacción del llamador; este puerto no reclama tareas ni envía mensajes.
 */
public interface OutboxRepository {
  /**
   * Reactiva un resultado existente para replay, preservando event_id y payload.
   *
   * @param key clave estable del resultado; no es la clave del recibo inbox
   * @return evento actualizado dentro de la transacción activa del llamador
   * @throws com.discordia.bis.application.exception.MessageConflict si no existe
   */
  OutboxEntry setPendingByKeyOrFailAndGet(String key);

  /**
   * Reabre un evento enviado y conserva su identidad y contenido. Requiere una transacción de
   * escritura que también admita la tarea de publicación si se reabrió el evento.
   *
   * @param eventId identidad existente
   * @param expectedType tipo contractual que autoriza la reapertura
   * @return true si pasó de SENT a PENDING; false si falta, difiere o ya está PENDING
   */
  boolean reopenSent(UUID eventId, String expectedType);

  /**
   * @param eventId identidad no nula del evento
   * @return evento persistido o vacío; la lectura no autoriza publicar ni comprueba tokens
   */
  Optional<OutboxEntry> findById(UUID eventId);

  /**
   * Inserta o actualiza un evento en la transacción del llamador; no publica al broker.
   *
   * @param entry evento completo con identidad, destino y payload estables
   */
  void save(OutboxEntry entry);

  /**
   * Marca SENT un evento PENDING o conserva uno SENT. Requiere una transacción activa; el llamador
   * coordina su atomicidad y comprueba el reclamo de la tarea.
   *
   * @param entry evento no nulo cuya identidad se actualiza; se comprueba el estado almacenado
   * @return true si quedó SENT; false si no existe
   * @throws com.discordia.bis.application.exception.MissingOutboxEvent si el estado impide
   *     confirmar
   */
  boolean markEntrySent(OutboxEntry entry);
}
