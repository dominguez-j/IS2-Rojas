package com.discordia.bis.application.model.valueObject;

/** Tipo de trabajo durable que identifica qué flujo puede reclamar y ejecutar una tarea. */
public enum TaskKind {
  /** Inspecciona una generación admitida por Pub/Sub y consolida su resultado durable. */
  VALIDATE_IMAGE,
  /**
   * Genera una miniatura estática recuperable de una carga aprobada, sin bloquear su validación.
   */
  GENERATE_THUMBNAIL,
  /** Admite TNs faltantes de aprobaciones persistidas; no ejecuta transformaciones. */
  RECOVER_MISSING_THUMBNAILS,
  /**
   * Ejecuta una obligación de baja admitida, desde su not_before, o un nuevo ciclo solicitado para
   * una baja agotada. El ejecutor de bajas instala marcadores, limpia generaciones autorizadas y
   * consolida el cierre; el payload identifica la obligación mediante deletion_id.
   */
  DELETE,
  /**
   * Recupera una obligación ACTIVE cuyo plazo llegó y que carece de tareas READY/RUNNING. El
   * ejecutor de bajas ejecuta el mismo procedimiento seguro que DELETE para esa deletion_id. No
   * recorre todos los buckets ni reactiva por sí solo obligaciones EXHAUSTED.
   */
  RECONCILE,
  /**
   * Publica un evento ya guardado en outbox, identificado por event_id en el payload de la tarea.
   * El ejecutor de outbox envía el mensaje y consolida outbox/tarea después de la confirmación del
   * broker sin retorno; no valida imágenes ni ejecuta bajas. Un reenvío conserva event_id.
   */
  PUBLISH_OUTBOX
}
