package com.discordia.bis.application.model.valueObject;

/**
 * Estado persistido del envío de un evento outbox; no expresa el estado de procesamiento en el
 * consumidor. Los nombres coinciden con los CHECK de PostgreSQL y se persisten sin ordinales.
 */
public enum OutboxState {
  /**
   * Evento durable pendiente de confirmar como enviado. Puede estar esperando capacidad/backoff o
   * en vuelo; una respuesta perdida permite republicarlo con el mismo event_id.
   */
  PENDING,

  /**
   * El broker confirmó positivamente la publicación sin retorno y se guardó la confirmación junto
   * con la tarea. No acredita procesamiento por el servicio de perfiles.
   */
  SENT,

  /**
   * Se registraron cinco fallos técnicos del ciclo de publicación. Se conserva el evento sin otro
   * intento automático; no se altera el resultado de validación ni se declara entrega exitosa.
   */
  EXHAUSTED
}
