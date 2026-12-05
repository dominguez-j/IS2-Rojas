package com.discordia.bis.application.usecase.outbox.publishPendingEvent;

import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.result.PublicationResult;

/** Publica un evento outbox y confirma su estado durable después del publisher confirm. */
public interface PublishPendingEventUseCase {
  /**
   * Consulta el evento del reclamo y lo envía al broker fuera de transacción. Después de una
   * confirmación positiva sin retorno, ConfirmPublicationUseCase marca outbox y tarea juntos en una
   * transacción corta. Ante falla técnica registra el reintento y solicita su log. No lee imágenes
   * ni llama a GCS.
   *
   * @param publicationTaskClaim reclamo no nulo con token de la tarea PUBLISH_OUTBOX
   * @return si se confirmó outbox y tarea; false no demuestra ausencia de envío externo
   * @throws RuntimeException si no se puede registrar el fallo durable
   */
  PublicationResult handle(TaskClaim publicationTaskClaim);
}
