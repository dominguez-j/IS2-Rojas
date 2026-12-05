package com.discordia.bis.application.model.valueObject;

/** Grupos de recuperación para tareas que LavinMQ despierta por identidad. */
public enum BrokerTaskFlow {
  /** Ejecuta una baja admitida cuya obligación pertenece a un avatar. */
  AVATAR_DELETE,

  /** Ejecuta una baja admitida cuya obligación pertenece a un emoji. */
  EMOJI_DELETE,

  /** Ejecuta una baja admitida cuya obligación pertenece al ícono de un servidor. */
  SERVER_ICON_DELETE,

  /** Ejecuta la validación de una generación admitida desde Pub/Sub. */
  VALIDATE_IMAGE,

  /** Ejecuta la miniatura admitida por una aprobación o por el barrido de faltantes. */
  GENERATE_THUMBNAIL,

  /** Continúa una obligación de baja activa mediante su tarea de reconciliación. */
  RECONCILE
}
