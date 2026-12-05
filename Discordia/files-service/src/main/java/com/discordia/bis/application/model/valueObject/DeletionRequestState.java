package com.discordia.bis.application.model.valueObject;

/**
 * Estado persistido de una obligación deletion_request; sus recibos y tareas tienen estados
 * independientes. Los nombres coinciden con los CHECK de PostgreSQL y se persisten sin ordinales.
 */
public enum DeletionRequestState {
  /**
   * Obligación pendiente de cierre físico. Puede estar esperando not_before, tener una tarea
   * ejecutándose o requerir recuperación focalizada; no implica que GCS ya esté limpio.
   */
  ACTIVE,

  /**
   * El ciclo automático agotó cinco fallos técnicos. La obligación y la tarea fallida se conservan;
   * una nueva solicitud numerada puede iniciar otro ciclo. La recuperación automática no la
   * reactiva.
   */
  EXHAUSTED,

  /**
   * Se consolidaron cierre, generaciones autorizadas y marcadores comprobados, y se creó la
   * confirmación durable. La publicación puede seguir pendiente o repetirse con el mismo event_id.
   */
  COMPLETED
}
