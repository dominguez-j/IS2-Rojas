package com.discordia.bis.application.model.valueObject;

/**
 * Estado persistido de un recibo inbox; no equivale al progreso calculado de una validación. Los
 * nombres coinciden con los CHECK de PostgreSQL y se persisten sin ordinales.
 */
public enum InboxState {
  /**
   * Solicitud de baja guardada junto con su obligación y tarea; permite ACK de recepción, pero no
   * confirma que GCS haya sido limpiado. No se usa como etapa pendiente de validación.
   */
  ADMITTED,

  /**
   * Procesamiento durable terminado. En validación conserva el resultado aprobado/rechazado y su
   * outbox; en baja indica que el recibo quedó resuelto. No acredita publicación o consumo del
   * evento.
   */
  COMPLETED,

  /**
   * Fallo técnico registrado. En validación permite reentrega según contador/backoff hasta cuatro
   * fallos; con cinco queda terminal sin rechazo de contenido. Las entradas malformadas nacen
   * FAILED con cinco fallos.
   */
  FAILED,

  /**
   * Recibo cerrado sin continuar el procesamiento. En validación corresponde a un upload cancelado
   * antes del resultado; en baja puede registrar una solicitud numerada obsoleta. No significa
   * purga del archivo.
   */
  CANCELLED
}
