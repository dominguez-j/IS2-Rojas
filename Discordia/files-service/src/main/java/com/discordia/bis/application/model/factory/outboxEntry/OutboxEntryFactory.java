package com.discordia.bis.application.model.factory.outboxEntry;

import com.discordia.bis.application.model.valueObject.DeletionContract;
import com.discordia.bis.application.model.valueObject.OutboxEntry;
import java.time.Instant;
import java.util.UUID;

/** Construye eventos PENDING con su destino contractual, sin publicar ni persistir. */
public interface OutboxEntryFactory {
  /**
   * @param eventId identidad estable de resultado
   * @param key identidad de validación
   * @param type tipo contractual decidido
   * @param payload JSON del contrato
   * @param time reloj durable a microsegundos
   * @return evento PENDING para publicar el resultado; no persiste ni envía
   */
  OutboxEntry createValidationResult(
      UUID eventId, String key, String type, String payload, Instant time);

  /**
   * @param eventId identidad no nula del resultado
   * @param key clave estable deletion:deletion_id
   * @param payload confirmación JSON válida
   * @param time reloj durable UTC a microsegundos
   * @param contract contrato del tipo de carga, que fija tipo de evento, exchange y routing key
   * @return evento de confirmación de baja, listo para persistir en su transacción
   */
  OutboxEntry createDeletionResult(
      UUID eventId, String key, String payload, Instant time, DeletionContract contract);

  /**
   * @param uploadId reservation and event identity
   * @param payload confirmation JSON for Messaging
   * @param time confirmed time in UTC at microsecond precision
   * @return pending attachment confirmation with its permanent replay key
   */
  OutboxEntry createAttachmentConfirmation(UUID uploadId, String payload, Instant time);
}
