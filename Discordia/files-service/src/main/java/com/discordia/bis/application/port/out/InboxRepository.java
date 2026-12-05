package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.valueObject.InboxEntry;
import java.util.List;
import java.util.Optional;

/** Recibos durables de entrada; no ejecuta ACK. Las escrituras se consolidan con sus efectos. */
public interface InboxRepository {
  /**
   * Inserta el recibo terminal de una entrega malformada; duplicado conserva la fila original.
   *
   * @param key identidad interna ya decidida por aplicación
   * @param eventId identidad del transporte
   * @param fingerprint huella del mensaje, sin su cuerpo
   */
  void recordMalformed(String key, String eventId, String fingerprint);

  /**
   * Consulta por clave estable sin insertar ni bloquear.
   *
   * @param key clave de operación no vacía, distinta de la clave de resultado outbox
   * @return recibo existente o vacío
   */
  Optional<InboxEntry> getByKey(String key);

  /**
   * Marca CANCELLED dentro de la transacción activa.
   *
   * @param key clave de un recibo existente
   * @throws com.discordia.bis.application.exception.MessageConflict si no existe
   */
  void cancelEntryByKeyOrFail(String key);

  /**
   * Marca COMPLETED dentro de la transacción activa; no confirma al broker.
   *
   * @param key clave de un recibo existente
   * @throws com.discordia.bis.application.exception.MessageConflict si no existe
   */
  void markCompletedByKeyOrFail(String key);

  /**
   * Completa únicamente recibos ADMITTED, sin alterar los cancelados.
   *
   * @param keys claves de recibos; lista vacía no produce cambios
   */
  void markCompletedByKeysIfStateIsAdmitted(List<String> keys);

  /**
   * Inserta o actualiza el recibo en la transacción del llamador.
   *
   * @param inboxEntry recibo completo; el caso de uso verifica duplicados y contenido previamente
   */
  void save(InboxEntry inboxEntry);
}
