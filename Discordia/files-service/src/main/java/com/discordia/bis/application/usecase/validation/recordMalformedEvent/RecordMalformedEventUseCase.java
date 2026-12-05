package com.discordia.bis.application.usecase.validation.recordMalformedEvent;

/** Registra una entrega Pub/Sub malformada como terminal antes de su ACK. */
public interface RecordMalformedEventUseCase {
  /**
   * Registra una entrega Pub/Sub malformada como terminal antes de su ACK. La persistencia confirma
   * una operación lógica en una transacción corta. No inspecciona imágenes ni publica un rechazo de
   * contenido.
   *
   * @param pubSubMessageId identidad no nula de la entrega
   * @param payloadFingerprint huella SHA-256 no nula del mensaje
   * @throws RuntimeException si falla la persistencia; el receptor no debe confirmar éxito
   */
  void handle(String pubSubMessageId, String payloadFingerprint);
}
