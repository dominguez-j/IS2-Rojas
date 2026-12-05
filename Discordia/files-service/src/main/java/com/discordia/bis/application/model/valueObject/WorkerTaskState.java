package com.discordia.bis.application.model.valueObject;

/**
 * Estado persistido de una worker_task; el tipo de operación está separado en TaskKind. Los nombres
 * coinciden con los CHECK de PostgreSQL y se persisten sin ordinales.
 */
public enum WorkerTaskState {
  /**
   * Tarea sin reserva, disponible cuando llega next_attempt_at. Incluye tareas nuevas y reintentos;
   * una fecha futura no ocupa un hilo esperando.
   */
  READY,

  /**
   * Tarea reclamada con token, dueño y vencimiento. Solo un token vigente puede renovar o
   * consolidar cambios; al vencer la reserva otro worker puede reclamarla. No cancela I/O externo
   * en vuelo.
   */
  RUNNING,

  /**
   * Se aplicó el cierre durable de la tarea y se liberaron token, dueño y vencimiento. El efecto
   * concreto depende del tipo DELETE, RECONCILE o PUBLISH_OUTBOX.
   */
  COMPLETED,

  /**
   * Se registró el quinto fallo técnico y se liberó la reserva. La fila fallida se conserva y no se
   * reclama automáticamente; otra solicitud autorizada puede generar una tarea distinta.
   */
  EXHAUSTED
}
